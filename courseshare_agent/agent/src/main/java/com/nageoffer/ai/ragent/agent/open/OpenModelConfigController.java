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

package com.nageoffer.ai.ragent.agent.open;

import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.convention.Result;
import com.nageoffer.ai.ragent.framework.web.Results;
import com.nageoffer.ai.ragent.user.service.ExternalUserService;
import com.nageoffer.ai.ragent.user.service.UserModelConfigService;
import com.nageoffer.ai.ragent.user.service.UserModelConfigService.CourseShareModelVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.function.Supplier;

@RestController
@RequestMapping("/open/v1/model-config")
@RequiredArgsConstructor
public class OpenModelConfigController {

    private static final String EXTERNAL_USER = "X-External-User";
    private final ExternalUserService externalUserService;
    private final UserModelConfigService modelConfig;

    @GetMapping
    public Result<CourseShareModelVO> get(@RequestHeader(EXTERNAL_USER) String externalUser) {
        return withUser(externalUser, modelConfig::getCourseShareConfig);
    }

    @PutMapping
    public Result<CourseShareModelVO> save(@RequestHeader(EXTERNAL_USER) String externalUser,
                                          @RequestBody KeyRequest request) {
        return withUser(externalUser, () -> modelConfig.saveCourseShareKey(request.apiKey()));
    }

    @DeleteMapping
    public Result<CourseShareModelVO> remove(@RequestHeader(EXTERNAL_USER) String externalUser) {
        return withUser(externalUser, () -> {
            modelConfig.remove();
            return new CourseShareModelVO(false, null);
        });
    }

    private Result<CourseShareModelVO> withUser(String externalUser, Supplier<CourseShareModelVO> action) {
        UserContext.set(externalUserService.ensureUser(externalUser, null));
        try {
            return Results.success(action.get());
        } finally {
            UserContext.clear();
        }
    }

    public record KeyRequest(String apiKey) {
        @Override
        public String toString() {
            return "KeyRequest[redacted]";
        }
    }
}
