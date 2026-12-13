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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nageoffer.ai.ragent.agent.config.AgentProperties;
import java.io.IOException;
import java.util.List;
import com.nageoffer.ai.ragent.agent.config.ConditionalOnAgentEngine;
import com.nageoffer.ai.ragent.agent.service.AgentChatService;
import com.nageoffer.ai.ragent.framework.context.CourseContext;
import com.nageoffer.ai.ragent.framework.context.CourseShareModelKeys;
import com.nageoffer.ai.ragent.framework.context.LoginUser;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.exception.ClientException;
import com.nageoffer.ai.ragent.framework.validation.ChatQuestion;
import com.nageoffer.ai.ragent.knowledge.service.CourseKbBindingService;
import com.nageoffer.ai.ragent.rag.service.VisionQaService;
import com.nageoffer.ai.ragent.study.service.LearningProfileService;
import com.nageoffer.ai.ragent.user.service.ExternalUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 对外开放的对话接口，供业务系统（课享）以服务身份调用
 * <p>
 * 与用户态 {@code /agent/v1/chat} 的差别只有两点：身份从哪来、鉴权怎么做。
 * 业务语义（会话、记忆、工具调用、SSE 协议）与用户态完全一致，所以直接复用 AgentChatService，
 * 不另写一套——两套实现早晚会走偏。
 */
@Slf4j
@RestController
@RequestMapping("/open/v1")
@ConditionalOnAgentEngine
@RequiredArgsConstructor
public class OpenChatController {

    /**
     * 业务系统的终端用户标识，这里是课享的 openid
     */
    private static final String HEADER_EXTERNAL_USER = "X-External-User";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AgentChatService agentChatService;
    private final AgentProperties agentProperties;
    private final ExternalUserService externalUserService;
    private final CourseKbBindingService courseKbBindingService;
    private final VisionQaService visionQaService;
    private final LearningProfileService learningProfileService;
    private final CourseShareModelKeys modelKeys;

    /**
     * 流式对话
     * <p>
     * 用 GET 是为了让业务系统也能直接用 EventSource（虽然服务端到服务端多用 WebClient 转发）。
     *
     * @param courseId 课程标识，指定后只检索该课程的资料
     */
    @GetMapping(value = "/chat", produces = "text/event-stream;charset=UTF-8")
    public SseEmitter chat(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                           @RequestParam @ChatQuestion String question,
                           @RequestParam(required = false) String conversationId,
                           @RequestParam(required = false) String workspace,
                           @RequestParam(required = false) String courseId) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        SseEmitter emitter = new SseEmitter(agentProperties.getSseTimeoutMs());
        // streamChat 的第一行就同步取 userId，之后才转异步，所以这里 set→调用→clear 是安全的
        UserContext.set(user);
        try {
            modelKeys.currentKey();
            if (!applyCourseScope(courseId)) {
                streamAnswer(emitter, "这门课还没有可检索的资料，请先上传课程资料。");
                return emitter;
            }
            agentChatService.streamChat(withScopeHint(withWeaknessHint(question, user.getUserId(), courseId), courseId),
                    conversationId, workspace, emitter);
        } catch (ClientException e) {
            streamError(emitter, e.getErrorMessage());
        } finally {
            CourseContext.clear();
            UserContext.clear();
        }
        return emitter;
    }

    private boolean applyCourseScope(String courseId) {
        if (courseId == null || courseId.isBlank()) {
            return true;
        }
        CourseKbBindingService.Binding binding = courseKbBindingService.findOnly(courseId);
        if (binding == null) {
            return false;
        }
        CourseContext.setScope(courseId, binding.collectionName());
        return true;
    }

    /**
     * 拍照问课件：上传一张课件图片 + 一个问题，结合本课资料由视觉语言模型作答
     * <p>
     * 与 {@link #chat} 共用课程隔离逻辑（{@link #applyCourseScope}），检索范围同样收窄到该课知识库。
     * VLM 为同步调用，结果通过 SSE 一次性推回（前端可用 fetch 读取流式响应）。
     */
    @PostMapping(value = "/vision-chat", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = "text/event-stream;charset=UTF-8")
    public SseEmitter visionChat(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                                 @RequestParam("image") MultipartFile image,
                                 @RequestParam @ChatQuestion String question,
                                 @RequestParam(required = false) String conversationId,
                                 @RequestParam(required = false) String courseId) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        SseEmitter emitter = new SseEmitter(agentProperties.getSseTimeoutMs());
        UserContext.set(user);
        try {
            modelKeys.currentKey();
            boolean searchCourseMaterials = applyCourseScope(courseId);
            byte[] bytes = image.getBytes();
            String answer = visionQaService.answer(bytes, image.getContentType(),
                    withScopeHint(withWeaknessHint(question, user.getUserId(), courseId), courseId),
                    searchCourseMaterials);
            streamAnswer(emitter, answer);
        } catch (ClientException e) {
            streamError(emitter, e.getErrorMessage());
        } catch (Exception e) {
            log.error("[拍照问课件] 处理失败, courseId={}", courseId, e);
            streamError(emitter, "图片识别服务暂时不可用，请稍后重试");
        } finally {
            CourseContext.clear();
            UserContext.clear();
        }
        return emitter;
    }

    /**
     * 每轮显式声明课程范围：长期记忆/历史对话都不能替代本轮的 courseId。
     */
    private String withScopeHint(String question, String courseId) {
        String scope = (courseId == null || courseId.isBlank())
                ? "本轮课程范围：全部课程（未限定，按全库检索）。回答「当前课程/课程空间」时必须说「全部课程（全库检索）」；不要根据长期记忆或历史对话推断具体课程。"
                : "本轮课程范围：courseId=" + courseId + "。只按该课程的检索范围回答，不要用其他课程或长期记忆替代。";
        return "（" + scope + "）" + question;
    }

    /**
     * 把学生的薄弱知识点拼进问题前缀，让 AI 助教在本轮辅导中优先照顾。
     * <p>
     * 放在请求级、拼到问题文本上（与课享后端的「课程上下文」同一思路），而不是写进人设——
     * 人设是单例缓存、跨用户共享，写进去会把 A 的薄弱点泄漏给 B，也会因为每次都变而频繁重建 Agent。
     */
    private String withWeaknessHint(String question, String userId, String courseId) {
        if (userId == null || userId.isBlank()) {
            return question;
        }
        List<LearningProfileService.WeaknessView> weak = learningProfileService.getTopWeakness(userId, courseId, 3);
        if (weak == null || weak.isEmpty()) {
            return question;
        }
        String points = weak.stream()
                .map(w -> "「" + w.kp() + "」（掌握度约 " + Math.round(w.mastery() * 100) + "%）")
                .reduce((a, b) -> a + "、" + b)
                .orElse("");
        return "（学习画像提示：该学生在以下知识点掌握度偏低，请辅导时优先讲解、多举例子并确认其是否真正理解——"
                + points + "）" + question;
    }

    private void streamAnswer(SseEmitter emitter, String answer) {
        try {
            emitter.send(SseEmitter.event().name("message")
                    .data(objectMapper.writeValueAsString(java.util.Map.of("type", "answer", "delta", answer))));
            emitter.send(SseEmitter.event().name("message")
                    .data(objectMapper.writeValueAsString(java.util.Map.of("type", "done"))));
            emitter.complete();
        } catch (IOException e) {
            emitter.completeWithError(e);
        }
    }

    private void streamError(SseEmitter emitter, String message) {
        try {
            emitter.send(SseEmitter.event().name("error").data(
                    objectMapper.writeValueAsString(java.util.Map.of("message", message))));
            emitter.complete();
        } catch (IOException e) {
            emitter.completeWithError(e);
        }
    }
}
