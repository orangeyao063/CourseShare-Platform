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

import com.nageoffer.ai.ragent.agent.config.ConditionalOnAgentEngine;
import com.nageoffer.ai.ragent.framework.context.CourseContext;
import com.nageoffer.ai.ragent.framework.context.CourseShareModelKeys;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.framework.context.LoginUser;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.convention.Result;
import com.nageoffer.ai.ragent.framework.web.Results;
import com.nageoffer.ai.ragent.study.controller.vo.ExerciseSetDetailVO;
import com.nageoffer.ai.ragent.study.service.AttemptService;
import com.nageoffer.ai.ragent.study.service.ExerciseGenerationService;
import com.nageoffer.ai.ragent.study.service.ExerciseService;
import com.nageoffer.ai.ragent.knowledge.service.CourseKbBindingService;
import com.nageoffer.ai.ragent.user.service.ExternalUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.ContentDisposition;
import org.springframework.web.bind.annotation.PathVariable;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 对外开放的出题接口，供业务系统（课享）调用
 * <p>
 * 返回的是完整套卷（含答案与解析）而不是一段文本：前端要把它渲染成可作答的答题卡，
 * 拿 Markdown 再去解析既慢又容易错位。
 */
@Slf4j
@RestController
@RequestMapping("/open/v1")
@ConditionalOnAgentEngine
@RequiredArgsConstructor
public class OpenExerciseController {

    private static final String HEADER_EXTERNAL_USER = "X-External-User";

    private final ExerciseGenerationService generationService;
    private final ExerciseService exerciseService;
    private final AttemptService attemptService;
    private final ExternalUserService externalUserService;
    private final CourseKbBindingService courseKbBindingService;
    private final CourseShareModelKeys modelKeys;

    @PostMapping("/exercises")
    public Result<ExerciseSetDetailVO> generate(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                                                @RequestBody GenerateRequest requestParam) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        UserContext.set(user);
        try {
            modelKeys.currentKey();
            if (requestParam.courseId() != null && !requestParam.courseId().isBlank()) {
                CourseKbBindingService.Binding binding = courseKbBindingService.findOnly(requestParam.courseId());
                if (binding == null) {
                    throw new ClientException("这门课还没有可用于出题的资料");
                }
                CourseContext.setScope(requestParam.courseId(), binding.collectionName());
            }
            ExerciseGenerationService.GeneratedExercise generated = generationService.generate(
                    new ExerciseGenerationService.GenerateRequest(
                            requestParam.topic(),
                            requestParam.count(),
                            requestParam.types(),
                            requestParam.difficulty(),
                            // 归属写外部账号名，套卷才查得到（detail 里会校验归属）
                            user.getUsername(),
                            requestParam.courseId()));
            return Results.success(exerciseService.detail(generated.setId()));
        } finally {
            CourseContext.clear();
            UserContext.clear();
        }
    }

    /**
     * 导出题目文档（Markdown：题目页 + 答案页）
     * <p>
     * 直接回文件流而不是返回文本：业务系统拿去做"下载"这件事，让它自己去拼附件头纯属多余。
     */
    @GetMapping("/exercises/{setId}/export")
    public void export(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                       @PathVariable String setId,
                       HttpServletResponse response) throws IOException {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        UserContext.set(user);
        try {
            ExerciseService.ExportFile file = exerciseService.exportMarkdown(setId);
            response.setContentType("text/markdown;charset=UTF-8");
            response.setHeader("Content-Disposition", ContentDisposition.attachment()
                    .filename(file.filename(), StandardCharsets.UTF_8)
                    .build()
                    .toString());
            response.getOutputStream().write(file.content().getBytes(StandardCharsets.UTF_8));
            response.flushBuffer();
        } finally {
            UserContext.clear();
        }
    }

    /**
     * 练习页拉取套卷详情（含题目与答案，供判分后回显）。身份与归属校验走 exerciseService.detail。
     */
    @GetMapping("/exercises/{setId}")
    public Result<ExerciseSetDetailVO> detail(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                                             @PathVariable String setId) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        UserContext.set(user);
        try {
            return Results.success(exerciseService.detail(setId));
        } finally {
            UserContext.clear();
        }
    }

    /**
     * 提交作答：后端重判分并刷新薄弱点，返回逐题对错与正确答案。
     * <p>
     * 判分权威在后端——前端只传「选了哪个下标」，答案以库里的 answerIndex 为准。
     */
    @PostMapping("/exercises/attempt")
    public Result<AttemptService.AttemptResult> attempt(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                                                       @RequestBody AttemptRequest requestParam) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        UserContext.set(user);
        try {
            AttemptService.AttemptResult result = attemptService.record(
                    user.getUserId(), requestParam.setId(), requestParam.submissionId(), requestParam.items());
            return Results.success(result);
        } finally {
            UserContext.clear();
        }
    }

    /**
     * 作答记录（错题本）：默认只看答错的，按提交时间倒序。
     */
    @GetMapping("/exercises/attempts")
    public Result<List<AttemptService.AttemptDetail>> attempts(
            @RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
            @RequestParam(required = false) String courseId,
            @RequestParam(value = "wrongOnly", defaultValue = "true") boolean wrongOnly,
            @RequestParam(value = "limit", defaultValue = "50") int limit) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        UserContext.set(user);
        try {
            return Results.success(attemptService.listAttempts(user.getUserId(), courseId, wrongOnly, limit));
        } finally {
            UserContext.clear();
        }
    }

    public record AttemptRequest(String setId, String submissionId, List<AttemptService.AttemptItem> items) {
    }

    /**
     * @param topic      出题范围，同时也是检索词
     * @param count      题量，0 用默认值
     * @param types      题型 single/multi/judge，空则单选+判断
     * @param difficulty 难度描述
     */
    public record GenerateRequest(String topic, int count, List<String> types, String difficulty,
                                  String courseId) {
    }
}
