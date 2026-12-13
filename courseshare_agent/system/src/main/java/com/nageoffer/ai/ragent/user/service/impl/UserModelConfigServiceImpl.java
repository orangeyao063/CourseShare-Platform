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

package com.nageoffer.ai.ragent.user.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.user.dao.entity.UserModelConfigDO;
import com.nageoffer.ai.ragent.user.dao.entity.UserDO;
import com.nageoffer.ai.ragent.user.dao.mapper.UserMapper;
import com.nageoffer.ai.ragent.user.dao.mapper.UserModelConfigMapper;
import com.nageoffer.ai.ragent.user.service.UserModelConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;

/**
 * 用户自带模型凭证实现
 * <p>
 * Key 用 AES-256-GCM 加密后落库，密钥来自 {@code ragent.user-model.secret}（未配置时退回开发默认值并告警）。
 * 对外只返回 {@code sk-****abcd} 形式的掩码；日志与异常信息一律不带明文。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserModelConfigServiceImpl implements UserModelConfigService {

    private static final String ALGO = "AES/GCM/NoPadding";

    private static final int IV_LENGTH = 12;

    private static final int TAG_BITS = 128;

    /**
     * 未配置密钥时的兜底值：只能防"直接读库就能用"，生产必须通过配置覆盖
     */
    private static final String DEV_SECRET = "ragent-dev-user-model-secret-please-override";

    private final UserModelConfigMapper mapper;
    private final UserMapper userMapper;

    @Value("${ragent.user-model.secret:${ragent.open-api.app-key:}}")
    private String secret;

    @Override
    public CourseShareModelVO getCourseShareConfig() {
        String key = courseShareKey(load());
        return new CourseShareModelVO(StrUtil.isNotBlank(key), mask(key));
    }

    @Override
    public CourseShareModelVO saveCourseShareKey(String apiKey) {
        String key = StrUtil.trimToEmpty(apiKey);
        if (!key.matches("sk-[A-Za-z0-9._-]{16,1024}")) {
            throw new ClientException("请填写完整的百炼 API Key");
        }
        SaveRequest request = new SaveRequest("bailian", baseUrl() + "/compatible-mode/v1", MODEL, key);
        VerifyResult result = verify(request);
        if (!result.ok()) {
            throw new ClientException(result.message());
        }
        save(request);
        return new CourseShareModelVO(true, mask(key));
    }

    @Override
    public String currentKey() {
        if (!UserContext.isCourseShareUser()) {
            return null;
        }
        String userId = UserContext.getUserId();
        if (StrUtil.isBlank(userId)) {
            // 文档索引消费者恢复的是上传者用户名。
            UserDO user = userMapper.selectOne(Wrappers.lambdaQuery(UserDO.class)
                    .eq(UserDO::getUsername, UserContext.getUsername()));
            userId = user == null ? null : user.getId();
        }
        String key = StrUtil.isBlank(userId) ? null : courseShareKey(load(userId));
        if (StrUtil.isBlank(key)) {
            throw new ClientException(KEY_REQUIRED);
        }
        return key;
    }

    @Value("${ragent.user-model.bailian-base-url:https://dashscope.aliyuncs.com}")
    private String bailianBaseUrl = BASE_URL;

    @Override
    public String baseUrl() {
        URI endpoint;
        try {
            endpoint = URI.create(bailianBaseUrl.strip());
        } catch (IllegalArgumentException e) {
            throw new ClientException("课享百炼地址格式不正确");
        }
        String host = endpoint.getHost();
        String path = StrUtil.nullToEmpty(endpoint.getRawPath()).replaceAll("/+$", "");
        if (!"https".equals(endpoint.getScheme()) || host == null
                || !host.matches("(?:dashscope(?:-intl|-us)?|cn-hongkong\\.dashscope|[a-z0-9-]+\\.[a-z0-9-]+\\.maas)\\.aliyuncs\\.com")
                || endpoint.getRawUserInfo() != null || endpoint.getPort() != -1
                || endpoint.getRawQuery() != null || endpoint.getRawFragment() != null
                || !(path.isEmpty() || "/compatible-mode/v1".equals(path))) {
            throw new ClientException("课享百炼地址必须是官方 HTTPS 接入地址");
        }
        return "https://" + host;
    }

    private String courseShareKey(UserModelConfigDO config) {
        return config != null && "bailian".equals(config.getProvider()) && Integer.valueOf(1).equals(config.getEnabled())
                ? decryptQuietly(config.getApiKeyCipher()) : null;
    }

    @Override
    public UserModelVO get() {
        UserModelConfigDO config = load();
        if (config == null) {
            return null;
        }
        return new UserModelVO(config.getProvider(), config.getBaseUrl(), config.getModel(),
                mask(decryptQuietly(config.getApiKeyCipher())),
                config.getVerifyMsg(),
                config.getVerifyTime() == null ? null : config.getVerifyTime().toString());
    }

    @Override
    public void save(SaveRequest request) {
        validate(request);
        String userId = requireUserId();
        UserModelConfigDO existing = load();
        String cipher = existing == null ? null : existing.getApiKeyCipher();
        // 空 Key 表示"只改模型不动凭证"，避免每次改模型都要重填一遍
        if (StrUtil.isNotBlank(request.apiKey())) {
            cipher = encrypt(request.apiKey().trim());
        }
        if (StrUtil.isBlank(cipher)) {
            throw new ClientException("请填写 API Key");
        }

        if (existing == null) {
            mapper.insert(UserModelConfigDO.builder()
                    .userId(userId)
                    .provider(request.provider().trim())
                    .baseUrl(StrUtil.removeSuffix(request.baseUrl().trim(), "/"))
                    .model(request.model().trim())
                    .apiKeyCipher(cipher)
                    .enabled(1)
                    .createTime(new Date())
                    .updateTime(new Date())
                    .deleted(0)
                    .build());
        } else {
            int updated = mapper.updateById(UserModelConfigDO.builder()
                    .id(existing.getId())
                    .provider(request.provider().trim())
                    .baseUrl(StrUtil.removeSuffix(request.baseUrl().trim(), "/"))
                    .model(request.model().trim())
                    .apiKeyCipher(cipher)
                    .enabled(1)
                    .updateTime(new Date())
                    .build());
            if (updated == 0) {
                throw new ClientException("模型设置已更改，请刷新后重试");
            }
        }
        log.info("用户模型配置已保存, userId={}, provider={}, model={}", userId,
                request.provider(), request.model());
    }

    @Override
    public void remove() {
        UserModelConfigDO existing = load();
        if (existing != null) {
            mapper.update(null, Wrappers.lambdaUpdate(UserModelConfigDO.class)
                    .eq(UserModelConfigDO::getId, existing.getId())
                    .set(UserModelConfigDO::getApiKeyCipher, null)
                    .set(UserModelConfigDO::getDeleted, 1)
                    .set(UserModelConfigDO::getUpdateTime, new Date()));
        }
    }

    @Override
    public VerifyResult verify(SaveRequest request) {
        validate(request);
        String apiKey = StrUtil.isNotBlank(request.apiKey())
                ? request.apiKey().trim()
                : decryptQuietly(load() == null ? null : load().getApiKeyCipher());
        if (StrUtil.isBlank(apiKey)) {
            return new VerifyResult(false, "请先填写 API Key", 0);
        }

        long start = System.currentTimeMillis();
        String url = StrUtil.removeSuffix(request.baseUrl().trim(), "/") + "/models";
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();
            HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Bearer " + apiKey)
                    .GET()
                    .build();
            HttpResponse<Void> response = client.send(httpRequest, HttpResponse.BodyHandlers.discarding());
            long cost = System.currentTimeMillis() - start;
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return new VerifyResult(true, "连接成功，模型列表可访问", cost);
            }
            return new VerifyResult(false, translate(response.statusCode()), cost);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new VerifyResult(false, "测试被中断", System.currentTimeMillis() - start);
        } catch (Exception e) {
            // 异常里可能带 URL，但不带 Key；仍只回一句人话给前端
            log.warn("用户模型连通测试失败, url={}", url, e);
            return new VerifyResult(false, "无法连接到该地址，请检查网络或 Base URL", System.currentTimeMillis() - start);
        }
    }

    /**
     * 把状态码翻成人话：用户看到 401 只会困惑，看到"Key 无效"才知道改哪儿
     */
    private String translate(int status) {
        return switch (status) {
            case 401, 403 -> "Key 无效或没有该模型权限";
            case 404 -> "地址不对，或该服务不提供 /models 接口";
            case 429 -> "请求过于频繁或额度已用尽";
            default -> status >= 500 ? "服务端异常（" + status + "），稍后再试" : "测试失败（HTTP " + status + "）";
        };
    }

    private void validate(SaveRequest request) {
        if (request == null) {
            throw new ClientException("请求不能为空");
        }
        if (StrUtil.isBlank(request.baseUrl())) {
            throw new ClientException("请填写 Base URL");
        }
        if (!StrUtil.startWithIgnoreCase(request.baseUrl().trim(), "http")) {
            throw new ClientException("Base URL 必须以 http:// 或 https:// 开头");
        }
        if (StrUtil.isBlank(request.model())) {
            throw new ClientException("请填写模型名");
        }
    }

    private UserModelConfigDO load() {
        return load(requireUserId());
    }

    private UserModelConfigDO load(String userId) {
        return mapper.selectOne(Wrappers.lambdaQuery(UserModelConfigDO.class)
                .eq(UserModelConfigDO::getUserId, userId)
                .last("limit 1"));
    }

    private String requireUserId() {
        String userId = UserContext.getUserId();
        if (StrUtil.isBlank(userId)) {
            throw new ClientException("未获取到当前登录用户");
        }
        return userId;
    }

    /**
     * 掩码只露前缀和后四位：既能确认"填对了"，又不足以被冒用
     */
    private String mask(String plain) {
        if (StrUtil.isBlank(plain)) {
            return null;
        }
        if (plain.length() <= 10) {
            return "****";
        }
        return plain.substring(0, Math.min(6, plain.length() - 4)) + "****" + plain.substring(plain.length() - 4);
    }

    private String decryptQuietly(String cipherText) {
        if (StrUtil.isBlank(cipherText)) {
            return null;
        }
        try {
            byte[] raw = Base64.getDecoder().decode(cipherText);
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(raw, 0, iv, 0, IV_LENGTH);
            Cipher cipher = Cipher.getInstance(ALGO);
            try {
                cipher.init(Cipher.DECRYPT_MODE, keySpec(), new GCMParameterSpec(TAG_BITS, iv));
                return new String(cipher.doFinal(raw, IV_LENGTH, raw.length - IV_LENGTH), StandardCharsets.UTF_8);
            } catch (javax.crypto.AEADBadTagException e) {
                if (StrUtil.isBlank(secret)) throw e;
                cipher.init(Cipher.DECRYPT_MODE, keySpec(DEV_SECRET), new GCMParameterSpec(TAG_BITS, iv));
                return new String(cipher.doFinal(raw, IV_LENGTH, raw.length - IV_LENGTH), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            // 密钥换过就会解不开，此时让用户重填而不是把服务搞挂
            log.warn("用户模型 Key 解密失败，可能更换过加密密钥，需要重新填写");
            return null;
        }
    }

    private String encrypt(String plain) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGO);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec(), new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            throw new ClientException("凭证加密失败，请联系管理员");
        }
    }

    private SecretKeySpec keySpec() throws Exception {
        String source = StrUtil.isBlank(secret) ? DEV_SECRET : secret;
        if (StrUtil.isBlank(secret)) {
            log.warn("未配置 ragent.user-model.secret，正在使用开发默认密钥；生产环境必须覆盖");
        }
        // 任意长度的配置串都散列成 256 位，避免要求用户手写 32 字节
        return keySpec(source);
    }

    private SecretKeySpec keySpec(String source) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(digest, "AES");
    }
}
