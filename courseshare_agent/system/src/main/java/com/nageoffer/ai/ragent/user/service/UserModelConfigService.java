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

package com.nageoffer.ai.ragent.user.service;

import com.nageoffer.ai.ragent.framework.context.CourseShareModelKeys;

/**
 * 用户自带模型凭证（BYOK）
 * <p>
 * 用户填自己的 Key，平台不承担 token 成本。对外只暴露掩码，明文永远不出服务端。
 */
public interface UserModelConfigService extends CourseShareModelKeys {

    CourseShareModelVO getCourseShareConfig();

    CourseShareModelVO saveCourseShareKey(String apiKey);

    record CourseShareModelVO(boolean configured, String apiKeyMasked) {
    }

    /**
     * 当前用户的配置，没配过返回 null
     */
    UserModelVO get();

    /**
     * 保存；apiKey 留空表示只改模型不动 Key
     */
    void save(SaveRequest request);

    /**
     * 删除配置，回到平台默认模型
     */
    void remove();

    /**
     * 连通性测试：用请求里的值（Key 为空则用已存的），不落库
     */
    VerifyResult verify(SaveRequest request);

    /**
     * 对外视图，Key 只给掩码
     */
    record UserModelVO(String provider, String baseUrl, String model,
                       String apiKeyMasked, String verifyMsg, String verifyTime) {
    }

    /**
     * 保存请求
     */
    record SaveRequest(String provider, String baseUrl, String model, String apiKey) {
        @Override
        public String toString() {
            return "SaveRequest[provider=" + provider + ", model=" + model + ", apiKey=redacted]";
        }
    }

    /**
     * 测试结果
     */
    record VerifyResult(boolean ok, String message, long latencyMs) {
    }
}
