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

package com.nageoffer.ai.ragent.user.controller;

import com.nageoffer.ai.ragent.framework.convention.Result;
import com.nageoffer.ai.ragent.framework.web.Results;
import com.nageoffer.ai.ragent.user.service.UserModelConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户自带模型凭证：让用户用自己的 Key 和模型
 * <p>
 * 返回结构里永远只有掩码，不提供"查看明文"的接口——有这条口子，XSS 就等于直接偷 Key。
 */
@RestController
@RequestMapping("/user/model-config")
@RequiredArgsConstructor
public class UserModelConfigController {

    private final UserModelConfigService userModelConfigService;

    /**
     * 当前用户的配置（未配置返回 null）
     */
    @GetMapping
    public Result<UserModelConfigService.UserModelVO> get() {
        return Results.success(userModelConfigService.get());
    }

    /**
     * 保存配置；apiKey 留空表示只改模型
     */
    @PutMapping
    public Result<Void> save(@RequestBody UserModelConfigService.SaveRequest request) {
        userModelConfigService.save(request);
        return Results.success();
    }

    /**
     * 连通性测试，不落库
     */
    @PostMapping("/verify")
    public Result<UserModelConfigService.VerifyResult> verify(
            @RequestBody UserModelConfigService.SaveRequest request) {
        return Results.success(userModelConfigService.verify(request));
    }

    /**
     * 删除配置，回到平台默认模型
     */
    @DeleteMapping
    public Result<Void> remove() {
        userModelConfigService.remove();
        return Results.success();
    }
}
