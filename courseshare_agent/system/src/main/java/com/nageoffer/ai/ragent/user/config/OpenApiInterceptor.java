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

package com.nageoffer.ai.ragent.user.config;

import cn.hutool.core.util.StrUtil;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 开放接口鉴权：校验 X-App-Key
 * <p>
 * 只拦 /open/**，用户态接口仍走 Sa-Token，两套通道互不影响。
 * 比较用 {@link MessageDigest#isEqual} 而不是 equals：后者逐字符短路，理论上能被时序探测出密钥前缀。
 */
@Slf4j
@RequiredArgsConstructor
public class OpenApiInterceptor implements HandlerInterceptor {

    private static final String HEADER_APP_KEY = "X-App-Key";

    private final OpenApiProperties properties;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!properties.isEnabled()) {
            throw new ClientException("开放接口未启用");
        }
        String expected = StrUtil.trimToEmpty(properties.getAppKey());
        if (expected.isEmpty()) {
            // 没配密钥就直接拒绝：宁可调不通，也不能变成任何人可调
            log.warn("开放接口已启用但未配置 app-key，拒绝访问: {}", request.getRequestURI());
            throw new ClientException("开放接口未正确配置");
        }
        String actual = StrUtil.trimToEmpty(request.getHeader(HEADER_APP_KEY));
        if (actual.isEmpty() || !MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8))) {
            log.warn("开放接口 AppKey 校验失败: uri={}, ip={}", request.getRequestURI(), request.getRemoteAddr());
            throw new ClientException("AppKey 无效");
        }
        return true;
    }
}
