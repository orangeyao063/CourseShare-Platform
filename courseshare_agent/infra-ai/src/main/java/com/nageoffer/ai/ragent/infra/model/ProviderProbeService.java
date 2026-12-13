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

package com.nageoffer.ai.ragent.infra.model;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.nageoffer.ai.ragent.framework.convention.ChatMessage;
import com.nageoffer.ai.ragent.framework.convention.ChatRequest;
import com.nageoffer.ai.ragent.infra.chat.ChatClient;
import com.nageoffer.ai.ragent.infra.chat.GenericOpenAICompatibleChatClient;
import com.nageoffer.ai.ragent.infra.config.AIModelProperties;
import com.nageoffer.ai.ragent.infra.config.ReloadableModelConfig;
import com.nageoffer.ai.ragent.infra.http.ModelClientErrorType;
import com.nageoffer.ai.ragent.infra.http.ModelClientException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 提供商连通性探测
 * <p>
 * 系统配置页上的「测试」按钮走这里。两段式策略：
 * <ol>
 *   <li><b>快路径</b>：把 chat 端点里的 {@code /chat/completions} 换成 {@code /models} 发一个 GET。
 *       OpenAI 兼容生态（OpenAI、vLLM、LM Studio、one-api、Ollama、硅基流动、DeepSeek、DashScope
 *       compatible-mode）基本都支持，毫秒级返回，能同时验证「地址对不对」「key 通不通」
 *       「模型名在不在列表里」；</li>
 *   <li><b>兜底</b>：列表接口 404/405 时退回最小对话请求。注意思考型模型（qwen3 系）会把
 *       token 预算全花在 reasoning 上，导致 content 为空 —— 这属于「链路通但没正文」，不能判为失败。</li>
 * </ol>
 * 刻意不抛异常：探测本身是诊断手段，任何失败都要变成结构化结果回给前端，而不是 500。
 */
@Slf4j
@Service
public class ProviderProbeService {

    /**
     * 列表探测超时：正常是毫秒级，10 秒足够区分「慢」和「不通」
     */
    private static final Duration MODELS_TIMEOUT = Duration.ofSeconds(10);

    /**
     * 对话探测超时：本地 8B 冷启动实测要 60-90 秒，给到 120 秒
     */
    private static final long CHAT_PROBE_TIMEOUT_MS = 120_000L;

    /**
     * 对话探测的输出预算。思考型模型光 reasoning 就能吃掉几百 token，给太小必然拿不到正文
     */
    private static final int PROBE_MAX_TOKENS = 256;

    private static final int MAX_ERROR_LENGTH = 240;
    private static final int MAX_REPLY_PREVIEW = 40;

    private static final Gson GSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private final ReloadableModelConfig modelConfig;
    private final Map<String, ChatClient> clientsByProvider;
    private final ChatClient fallbackClient;

    public ProviderProbeService(ReloadableModelConfig modelConfig, List<ChatClient> clients) {
        this.modelConfig = modelConfig;
        this.clientsByProvider = clients.stream()
                .collect(Collectors.toMap(ChatClient::provider, c -> c, (a, b) -> a));
        this.fallbackClient = this.clientsByProvider.get(GenericOpenAICompatibleChatClient.CLIENT_ID);
    }

    /**
     * 探测指定提供商
     *
     * @param providerId 提供商标识，对应 ai.providers 的 key
     * @param model      模型名；为空时自动取该提供商下第一个 chat 候选
     */
    public ProbeResult probe(String providerId, String model) {
        AIModelProperties properties = modelConfig.current();
        Map<String, AIModelProperties.ProviderConfig> providers = properties.getProviders();
        AIModelProperties.ProviderConfig provider = providers == null ? null : providers.get(providerId);
        if (provider == null) {
            return ProbeResult.fail(providerId, model, "提供商不存在，检查 ai.providers." + providerId);
        }
        Map<String, String> endpoints = provider.getEndpoints();
        String chatPath = endpoints == null ? null : endpoints.get("chat");
        if (chatPath == null || chatPath.isBlank()) {
            return ProbeResult.fail(providerId, model, "该提供商未配置 chat 端点，无法探测");
        }

        String resolvedModel = resolveModel(properties, providerId, model);
        if (resolvedModel == null) {
            return ProbeResult.fail(providerId, model,
                    "没有可用于探测的模型名：该提供商未出现在 ai.chat.candidates 中，请手动指定模型");
        }

        ProbeResult modelsResult = probeModels(provider, chatPath, providerId, resolvedModel);
        if (modelsResult != null) {
            return modelsResult;
        }
        return probeChat(provider, providerId, resolvedModel);
    }

    // ==================== 快路径：模型列表 ====================

    /**
     * @return 探测结果；列表接口不支持（404/405/501）时返回 null，表示交给对话探测兜底
     */
    private ProbeResult probeModels(AIModelProperties.ProviderConfig provider,
                                    String chatPath,
                                    String providerId,
                                    String model) {
        String modelsUrl = toModelsUrl(provider.getUrl(), chatPath);
        if (modelsUrl == null) {
            return null;
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(modelsUrl))
                .timeout(MODELS_TIMEOUT)
                .GET();
        String apiKey = provider.getApiKey();
        if (apiKey != null && !apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKey);
        }

        long start = System.currentTimeMillis();
        try {
            HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            long cost = System.currentTimeMillis() - start;
            int status = response.statusCode();

            if (status == 401 || status == 403) {
                return ProbeResult.fail(providerId, model,
                        "鉴权失败 HTTP " + status + "，检查 api-key", cost, "models", modelsUrl);
            }
            if (status == 404 || status == 405 || status == 501) {
                // 网关不支持列表接口，交给对话探测
                log.debug("提供商 {} 不支持 /models 探测，改用对话探测", providerId);
                return null;
            }
            if (status >= 400) {
                return ProbeResult.fail(providerId, model,
                        "HTTP " + status + "：" + truncate(response.body()), cost, "models", modelsUrl);
            }

            List<String> models = parseModelIds(response.body());
            if (models.isEmpty()) {
                return ProbeResult.ok(providerId, model, "models", cost, modelsUrl,
                        "端点可达（列表为空，部分网关不返回模型列表）");
            }
            if (models.contains(model)) {
                return ProbeResult.ok(providerId, model, "models", cost, modelsUrl,
                        "端点可达，模型在列表中（共 " + models.size() + " 个）");
            }
            String sample = models.size() <= 5
                    ? String.join(", ", models)
                    : String.join(", ", models.subList(0, 5)) + " 等 " + models.size() + " 个";
            return ProbeResult.partial(providerId, model, cost, modelsUrl,
                    "端点与鉴权正常，但列表里没有 " + model + "；可用：" + sample);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ProbeResult.fail(providerId, model, "探测被中断");
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            // 连不上/超时属于确定性失败，不必再退回对话探测
            return ProbeResult.fail(providerId, model,
                    "连不上 " + modelsUrl + "：" + truncate(e.getMessage()), cost, "models", modelsUrl);
        }
    }

    /**
     * 由 chat 端点推导列表端点：{@code /v1/chat/completions → /v1/models}
     */
    private String toModelsUrl(String baseUrl, String chatPath) {
        if (chatPath == null || !chatPath.contains("/chat/completions")) {
            return null;
        }
        String path = chatPath.replace("/chat/completions", "/models");
        String base = baseUrl == null ? "" : baseUrl;
        if (base.endsWith("/") && path.startsWith("/")) {
            return base + path.substring(1);
        }
        if (!base.isEmpty() && !base.endsWith("/") && !path.startsWith("/")) {
            return base + "/" + path;
        }
        return base + path;
    }

    private List<String> parseModelIds(String body) {
        List<String> ids = new ArrayList<>();
        try {
            JsonObject json = GSON.fromJson(body, JsonObject.class);
            if (json == null) {
                return ids;
            }
            JsonElement data = json.get("data");
            if (data != null && data.isJsonArray()) {
                JsonArray array = data.getAsJsonArray();
                for (JsonElement element : array) {
                    if (element.isJsonObject() && element.getAsJsonObject().has("id")) {
                        ids.add(element.getAsJsonObject().get("id").getAsString());
                    }
                }
            }
        } catch (RuntimeException e) {
            log.debug("模型列表解析失败: {}", truncate(body));
        }
        return ids;
    }

    // ==================== 兜底：最小对话 ====================

    private ProbeResult probeChat(AIModelProperties.ProviderConfig provider, String providerId, String resolvedModel) {
        ChatClient client = clientsByProvider.get(providerId);
        if (client == null) {
            client = fallbackClient;
        }
        if (client == null) {
            return ProbeResult.fail(providerId, resolvedModel, "没有可用的客户端实现");
        }

        AIModelProperties.ModelCandidate candidate = new AIModelProperties.ModelCandidate();
        candidate.setId("probe-" + providerId);
        candidate.setProvider(providerId);
        candidate.setModel(resolvedModel);
        candidate.setEnabled(Boolean.TRUE);
        ModelTarget target = new ModelTarget(candidate.getId(), candidate, provider, CHAT_PROBE_TIMEOUT_MS);

        ChatRequest request = ChatRequest.builder()
                .messages(List.of(new ChatMessage(ChatMessage.Role.USER, "请只回复两个字符：ok")))
                .temperature(0.0)
                .maxTokens(PROBE_MAX_TOKENS)
                .thinking(Boolean.FALSE)
                .build();

        String clientName = client.getClass().getSimpleName();
        long start = System.currentTimeMillis();
        try {
            String reply = client.chat(request, target);
            long cost = System.currentTimeMillis() - start;
            log.info("提供商探测成功(对话): provider={}, model={}, client={}, 耗时={}ms", providerId, resolvedModel, clientName, cost);
            return ProbeResult.ok(providerId, resolvedModel, "chat", cost, null, preview(reply));
        } catch (ModelClientException e) {
            long cost = System.currentTimeMillis() - start;
            // 思考型模型可能把 token 全花在 reasoning 上，content 为空但链路是通的，不能误判为连不通
            if (e.getErrorType() == ModelClientErrorType.INVALID_RESPONSE
                    && e.getMessage() != null && e.getMessage().contains("content 为空白")) {
                log.info("提供商探测成功（无正文但端点可达）: provider={}, model={}", providerId, resolvedModel);
                return ProbeResult.ok(providerId, resolvedModel, "chat", cost, null,
                        "端点可达，但只返回了推理内容（思考模式占满 token），属正常情况");
            }
            log.warn("提供商探测失败: provider={}, model={}, err={}", providerId, resolvedModel, e.getMessage());
            return ProbeResult.fail(providerId, resolvedModel, truncate(e.getMessage()), cost, "chat", null);
        } catch (RuntimeException e) {
            long cost = System.currentTimeMillis() - start;
            log.warn("提供商探测异常: provider={}, model={}", providerId, resolvedModel, e);
            return ProbeResult.fail(providerId, resolvedModel, truncate(e.getMessage()), cost, "chat", null);
        }
    }

    // ==================== 工具方法 ====================

    private String resolveModel(AIModelProperties properties, String providerId, String model) {
        if (model != null && !model.isBlank()) {
            return model.trim();
        }
        AIModelProperties.ModelGroup chat = properties.getChat();
        if (chat == null || chat.getCandidates() == null) {
            return null;
        }
        return chat.getCandidates().stream()
                .filter(c -> c != null && providerId.equalsIgnoreCase(c.getProvider()))
                .map(AIModelProperties.ModelCandidate::getModel)
                .filter(m -> m != null && !m.isBlank())
                .findFirst()
                .orElse(null);
    }

    private String preview(String reply) {
        if (reply == null) {
            return "";
        }
        String trimmed = reply.trim().replaceAll("\\s+", " ");
        return trimmed.length() <= MAX_REPLY_PREVIEW ? trimmed : trimmed.substring(0, MAX_REPLY_PREVIEW) + "...";
    }

    private String truncate(String message) {
        if (message == null) {
            return "未知错误";
        }
        String oneLine = message.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= MAX_ERROR_LENGTH ? oneLine : oneLine.substring(0, MAX_ERROR_LENGTH) + "...";
    }

    /**
     * 探测结果
     *
     * @param ok        是否可用
     * @param provider  提供商标识
     * @param model     实际使用的模型名
     * @param mode      探测方式：models（列表接口）/ chat（最小对话）
     * @param latencyMs 耗时（毫秒）
     * @param reply     结论文案
     * @param partial   端点通、但模型名不在列表里，需要人工确认
     * @param endpoint  实际请求的地址，方便对照配置
     */
    public record ProbeResult(boolean ok,
                              String provider,
                              String model,
                              String mode,
                              long latencyMs,
                              String reply,
                              boolean partial,
                              String endpoint) {

        static ProbeResult ok(String provider, String model, String mode, long latencyMs, String endpoint, String reply) {
            return new ProbeResult(true, provider, model, mode, latencyMs, reply, false, endpoint);
        }

        static ProbeResult partial(String provider, String model, long latencyMs, String endpoint, String reply) {
            return new ProbeResult(true, provider, model, "models", latencyMs, reply, true, endpoint);
        }

        static ProbeResult fail(String provider, String model, String message) {
            return new ProbeResult(false, provider, model, null, 0L, message, false, null);
        }

        static ProbeResult fail(String provider, String model, String message, long latencyMs, String mode, String endpoint) {
            return new ProbeResult(false, provider, model, mode, latencyMs, message, false, endpoint);
        }
    }
}
