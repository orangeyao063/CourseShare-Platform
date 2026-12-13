/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.nageoffer.ai.ragent.infra.config;

import com.nageoffer.ai.ragent.infra.model.ChatTierConfigValidator;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 可热加载的模型配置
 * <p>
 * {@link AIModelProperties} 是启动期绑定的普通 {@code @ConfigurationProperties}，改配置文件必须重启进程，
 * 这在「反复调整模型、试不同供应商」的阶段很难受。本类提供一条不需要重启的通道：
 * <ol>
 *   <li>可选的外部覆盖文件（默认 {@code config/ai-override.yaml}，相对进程工作目录）优先级最高，
 *       和 application.yaml / 环境变量按 key 逐项合并（覆盖文件里没写的 key 继续用原配置）；</li>
 *   <li>重新绑定成一份全新的 {@link AIModelProperties}，先跑档位校验，
 *       校验不通过直接抛错、线上配置保持不变（避免写坏一份配置把服务打挂）；</li>
 *   <li>校验通过后把字段逐个写回**同一个** {@link AIModelProperties} 实例，
 *       所有既有注入点（ModelSelector / 各 ChatClient / Settings 接口）无需感知即可读到新配置。</li>
 * </ol>
 * 写回同一个实例是刻意设计：全仓所有消费者持有的都是这个 bean 的引用，只要它不变，就不存在「谁还拿着旧对象」的问题。
 */
@Slf4j
@Component
public class ReloadableModelConfig {

    private static final String OVERRIDE_SOURCE_PREFIX = "aiOverride";

    /**
     * Spring Boot 挂在 Environment 上的属性源快照名（ConfigurationPropertySourcesPropertySource.NAME）
     */
    private static final String CONFIGURATION_PROPERTIES_SOURCE = "configurationProperties";

    private final ConfigurableEnvironment environment;
    private final AIModelProperties properties;
    private final ChatTierConfigValidator validator;
    private final String overridePath;

    private final AtomicLong version = new AtomicLong(1);
    private volatile LocalDateTime lastReloadAt;

    public ReloadableModelConfig(ConfigurableEnvironment environment,
                                 AIModelProperties properties,
                                 ChatTierConfigValidator validator,
                                 @Value("${ragent.model-config.override-path:config/ai-override.yaml}") String overridePath) {
        this.environment = environment;
        this.properties = properties;
        this.validator = validator;
        this.overridePath = overridePath;
    }

    /**
     * 启动时自动合并一次覆盖文件
     * <p>
     * 覆盖文件原先只在手动调 {@code /admin/model-config/reload} 时被读取，进程一重启，
     * Agent 主模型就退回 application.yaml 里那个空 api-key（表现为对话 50ms 内中断）。
     * 放在这里而不是依赖 EnvironmentPostProcessor：绑定与校验逻辑只有一份，避免两套实现漂移。
     * <p>
     * 失败只告警不阻断启动——覆盖文件写错了也不该让整个服务起不来。
     */
    @PostConstruct
    public void loadOverrideOnStartup() {
        try {
            ReloadResult result = reload();
            log.info("启动期已合并模型覆盖配置: version={}, 文件={}, apiKey 变更={}",
                    result.version(), result.overridePath(), result.apiKeyChangedProviders());
        } catch (Exception e) {
            log.warn("启动期合并模型覆盖配置失败，继续使用 application.yaml 中的配置: {}", e.getMessage());
        }
    }

    /**
     * 当前生效的配置对象（始终是同一个实例，热加载后内容会变）
     */
    public AIModelProperties current() {
        return properties;
    }

    /**
     * 覆盖文件的绝对路径，供前端提示「该改哪个文件」
     */
    public String overrideLocation() {
        return resolveOverridePath().toString();
    }

    public long version() {
        return version.get();
    }

    /**
     * 重新加载模型配置
     *
     * @return 本次加载的差异摘要
     * @throws IllegalStateException 覆盖文件读取失败、绑定失败或新配置校验不通过
     */
    public synchronized ReloadResult reload() {
        long start = System.currentTimeMillis();
        Path path = resolveOverridePath();
        List<PropertySource<?>> overrideSources = loadOverride(path);

        AIModelProperties fresh = bind(overrideSources);
        // 先校验后替换：校验不过就抛出，线上配置原样保留
        validator.validate(fresh);

        Diff diff = diff(properties, fresh);
        apply(fresh);

        long versionNo = version.incrementAndGet();
        lastReloadAt = LocalDateTime.now();
        long cost = System.currentTimeMillis() - start;
        log.info("模型配置已热加载: version={}, 覆盖文件={}, provider={}, chat 候选={}, 耗时={}ms, 新增 provider={}, 移除 provider={}",
                versionNo, path.getFileName(), fresh.getProviders() == null ? 0 : fresh.getProviders().size(),
                chatCandidateCount(fresh), cost, diff.addedProviders(), diff.removedProviders());

        return new ReloadResult(
                versionNo,
                lastReloadAt.toString(),
                path.toString(),
                !overrideSources.isEmpty(),
                fresh.getProviders() == null ? 0 : fresh.getProviders().size(),
                chatCandidateCount(fresh),
                tiers(fresh),
                diff.addedProviders(),
                diff.removedProviders(),
                diff.addedChatModels(),
                diff.removedChatModels(),
                diff.apiKeyChangedProviders(),
                cost
        );
    }

    // ==================== 内部实现 ====================

    private Path resolveOverridePath() {
        return Paths.get(overridePath).toAbsolutePath().normalize();
    }

    /**
     * 读取覆盖文件；不存在或不可读时返回空列表（视为「只用 application.yaml」）
     */
    private List<PropertySource<?>> loadOverride(Path path) {
        if (!Files.isReadable(path)) {
            log.info("模型配置覆盖文件不存在，使用 application.yaml 中的配置: {}", path);
            return List.of();
        }
        try {
            return new YamlPropertySourceLoader().load(OVERRIDE_SOURCE_PREFIX, new FileSystemResource(path));
        } catch (IOException e) {
            throw new IllegalStateException("读取模型配置覆盖文件失败: " + path, e);
        }
    }

    /**
     * 用「环境原有属性源 + 覆盖文件」的合成视图重新绑定出一份完整配置
     * <p>
     * 不能分两次 bind 再后处理合并：Map 型字段（providers）第二次 bind 会整体替换，
     * 覆盖文件里只写一个 provider 会把其余 provider 全冲掉。合成属性源后由 Binder 逐 key 解析，
     * 实测语义（2026-10-22 验证）：
     * <ul>
     *   <li><b>Map</b>（providers、tiers）：逐 key 合并 —— 只写 {@code ai.providers.ollama.url} 就只改这一项；</li>
     *   <li><b>List</b>（candidates、tier.candidates）：整体替换 —— 写了一个元素就只剩这一个，
     *       所以覆盖列表时必须把完整列表写全，否则档位校验会报「引用了未登记的 id」并拒绝加载。</li>
     * </ul>
     */
    private AIModelProperties bind(List<PropertySource<?>> overrideSources) {
        StandardEnvironment overlay = new StandardEnvironment();
        MutablePropertySources sources = overlay.getPropertySources();
        // 逆序 addFirst：YAML 多文档时靠后的文档优先级更高
        for (int i = overrideSources.size() - 1; i >= 0; i--) {
            sources.addFirst(overrideSources.get(i));
        }
        for (PropertySource<?> source : environment.getPropertySources()) {
            // 跳过 Spring Boot 启动期已挂上的 ConfigurationPropertySources 快照：
            // 它是「当时那份属性源」的缓存视图，复制过来会让 Binder 优先用它，覆盖文件就被忽略了。
            // 该类是包级私有的，只能按名字识别（ConfigurationPropertySourcesPropertySource.NAME）
            if (CONFIGURATION_PROPERTIES_SOURCE.equals(source.getName())) {
                continue;
            }
            if (!sources.contains(source.getName())) {
                sources.addLast(source);
            }
        }

        AIModelProperties bound;
        try {
            bound = Binder.get(overlay)
                    .bind("ai", Bindable.of(AIModelProperties.class))
                    .orElseThrow(() -> new IllegalStateException("配置中不存在 ai 节点"));
        } catch (RuntimeException e) {
            throw new IllegalStateException("模型配置绑定失败: " + e.getMessage(), e);
        }
        return bound;
    }

    /**
     * 逐字段写回线上单例，保持对象引用不变
     */
    private void apply(AIModelProperties fresh) {
        properties.setProviders(fresh.getProviders() == null ? new HashMap<>() : fresh.getProviders());
        properties.setChat(fresh.getChat());
        properties.setEmbedding(fresh.getEmbedding());
        properties.setRerank(fresh.getRerank());
        properties.setVlm(fresh.getVlm());
        properties.setSelection(fresh.getSelection());
        properties.setStream(fresh.getStream());
    }

    private Diff diff(AIModelProperties old, AIModelProperties fresh) {
        Map<String, AIModelProperties.ProviderConfig> oldProviders = safeProviders(old);
        Map<String, AIModelProperties.ProviderConfig> newProviders = safeProviders(fresh);

        Set<String> addedProviders = new LinkedHashSet<>(newProviders.keySet());
        addedProviders.removeAll(oldProviders.keySet());
        Set<String> removedProviders = new LinkedHashSet<>(oldProviders.keySet());
        removedProviders.removeAll(newProviders.keySet());

        // 只报「哪个 provider 的 key 变了」，绝不把 key 本身写进日志或响应
        List<String> keyChanged = new ArrayList<>();
        for (String id : newProviders.keySet()) {
            AIModelProperties.ProviderConfig before = oldProviders.get(id);
            AIModelProperties.ProviderConfig after = newProviders.get(id);
            if (before == null || after == null) {
                continue;
            }
            boolean beforeHasKey = before.getApiKey() != null && !before.getApiKey().isBlank();
            boolean afterHasKey = after.getApiKey() != null && !after.getApiKey().isBlank();
            boolean beforeKeyDiffers = !Objects.equals(before.getApiKey(), after.getApiKey());
            if (beforeHasKey != afterHasKey || (afterHasKey && beforeKeyDiffers)) {
                keyChanged.add(id);
            }
        }

        Set<String> oldModels = chatModelIds(old);
        Set<String> newModels = chatModelIds(fresh);
        Set<String> addedModels = new LinkedHashSet<>(newModels);
        addedModels.removeAll(oldModels);
        Set<String> removedModels = new LinkedHashSet<>(oldModels);
        removedModels.removeAll(newModels);

        return new Diff(List.copyOf(addedProviders), List.copyOf(removedProviders),
                List.copyOf(addedModels), List.copyOf(removedModels), List.copyOf(keyChanged));
    }

    private Map<String, AIModelProperties.ProviderConfig> safeProviders(AIModelProperties props) {
        Map<String, AIModelProperties.ProviderConfig> providers = props.getProviders();
        return providers == null ? Collections.emptyMap() : providers;
    }

    private Set<String> chatModelIds(AIModelProperties props) {
        AIModelProperties.ModelGroup group = props.getChat();
        if (group == null || group.getCandidates() == null) {
            return Collections.emptySet();
        }
        Set<String> ids = new LinkedHashSet<>();
        for (AIModelProperties.ModelCandidate candidate : group.getCandidates()) {
            if (candidate != null && candidate.getId() != null) {
                ids.add(candidate.getId());
            }
        }
        return ids;
    }

    private int chatCandidateCount(AIModelProperties props) {
        return chatModelIds(props).size();
    }

    private List<String> tiers(AIModelProperties props) {
        AIModelProperties.ModelGroup group = props.getChat();
        if (group == null || group.getTiers() == null) {
            return List.of();
        }
        return List.copyOf(group.getTiers().keySet());
    }

    private record Diff(List<String> addedProviders,
                        List<String> removedProviders,
                        List<String> addedChatModels,
                        List<String> removedChatModels,
                        List<String> apiKeyChangedProviders) {
    }

    /**
     * 热加载结果摘要
     */
    public record ReloadResult(long version,
                               String reloadedAt,
                               String overridePath,
                               boolean overrideFileFound,
                               int providerCount,
                               int chatModelCount,
                               List<String> tiers,
                               List<String> addedProviders,
                               List<String> removedProviders,
                               List<String> addedChatModels,
                               List<String> removedChatModels,
                               List<String> apiKeyChangedProviders,
                               long durationMs) {
    }
}
