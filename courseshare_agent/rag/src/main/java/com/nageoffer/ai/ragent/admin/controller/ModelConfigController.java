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

package com.nageoffer.ai.ragent.admin.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.nageoffer.ai.ragent.framework.convention.Result;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.framework.web.Results;
import com.nageoffer.ai.ragent.infra.config.ReloadableModelConfig;
import com.nageoffer.ai.ragent.infra.model.ProviderProbeService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模型配置运维接口
 * <p>
 * 两个用途：不重启进程地重新加载模型配置（改 {@code config/ai-override.yaml} 后点一下即可），
 * 以及逐个探测提供商的连通性，把失败原因暴露在页面上而不是等线上报错。
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/model-config")
@SaCheckRole("admin")
public class ModelConfigController {

    private final ReloadableModelConfig reloadableModelConfig;
    private final ProviderProbeService providerProbeService;

    /**
     * 当前配置版本与覆盖文件位置
     */
    @GetMapping
    public Result<ModelConfigInfo> info() {
        return Results.success(new ModelConfigInfo(
                reloadableModelConfig.version(),
                reloadableModelConfig.overrideLocation()));
    }

    /**
     * 重新加载模型配置；新配置校验失败时返回具体错误，线上配置保持不变
     */
    @PostMapping("/reload")
    public Result<ReloadableModelConfig.ReloadResult> reload() {
        try {
            return Results.success(reloadableModelConfig.reload());
        } catch (IllegalStateException e) {
            throw new ClientException(e.getMessage());
        }
    }

    /**
     * 探测指定提供商连通性
     */
    @PostMapping("/probe")
    public Result<ProviderProbeService.ProbeResult> probe(@RequestBody ProbeRequest request) {
        if (request == null || request.getProvider() == null || request.getProvider().isBlank()) {
            throw new ClientException("provider 不能为空");
        }
        return Results.success(providerProbeService.probe(request.getProvider().trim(), request.getModel()));
    }

    /**
     * 配置元信息
     */
    public record ModelConfigInfo(long version, String overridePath) {
    }

    /**
     * 探测入参
     */
    @Data
    public static class ProbeRequest {

        /**
         * 提供商标识，对应 ai.providers 的 key
         */
        private String provider;

        /**
         * 模型名，留空则取该提供商下第一个 chat 候选
         */
        private String model;
    }
}
