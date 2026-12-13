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

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 对外开放接口配置：供业务系统（课享）以服务身份调用
 * <p>
 * 与用户态登录（Sa-Token）是两条独立通道：外部系统用 AppKey 证明"我是可信系统"，
 * 再用 {@code X-External-User} 告诉本系统"我在替哪个终端用户操作"。
 */
@Data
@Component
@ConfigurationProperties(prefix = "ragent.open-api")
public class OpenApiProperties {

    /**
     * 是否启用开放接口。默认关闭——不开的话 /open/** 一律 404，避免误暴露
     */
    private boolean enabled = false;

    /**
     * 服务间共享密钥，调用方放在 X-App-Key 头里
     * <p>
     * 生产环境必须通过环境变量注入，且长度不少于 32 位随机字符
     */
    private String appKey;

    @PostConstruct
    void validateAppKey() {
        appKey = appKey == null ? "" : appKey.trim();
        if (enabled && (appKey.length() < 32 || appKey.startsWith("dev-"))) {
            throw new IllegalStateException("Set RAGENT_OPEN_API_KEY to a random secret of at least 32 characters");
        }
    }
}
