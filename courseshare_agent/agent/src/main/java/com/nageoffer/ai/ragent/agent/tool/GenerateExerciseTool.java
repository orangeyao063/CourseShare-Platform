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

package com.nageoffer.ai.ragent.agent.tool;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import com.nageoffer.ai.ragent.agent.trace.AgentToolBodyTracer;
import com.nageoffer.ai.ragent.framework.context.CourseContext;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.context.LoginUser;
import com.nageoffer.ai.ragent.study.service.ExerciseGenerationService;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 出题工具：按用户当前这句话，从知识库取原文直接出题，并把文档回给对话
 * <p>
 * 与「资料加工」的分工：那里是整份课件切段跑几分钟的批量活；这里是一次检索一次生成，
 * 用户说完就想看到结果。产物同时落题库（可再去刷题）与文档（对话里直接下载）。
 */
@Slf4j
@RequiredArgsConstructor
public class GenerateExerciseTool implements AgentTool {

    public static final String TOOL_NAME = "generate_exercise";

    public static final String OWNER_CONTEXT_KEY = "exerciseOwner";
    public static final String DISPLAY_NAME = "生成练习题";

    /**
     * 前端据此把工具结果渲染成文件卡片；放在结果末尾，形如 {@code [[FILE:{...}]]}
     */
    public static final String FILE_MARKER = "[[FILE:";

    private static final String PARAM_TOPIC = "topic";
    private static final String PARAM_COUNT = "count";
    private static final String PARAM_TYPES = "types";
    private static final String PARAM_DIFFICULTY = "difficulty";

    private final String description;

    private final ExerciseGenerationService generationService;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public String getDescription() {
        return description;
    }

    @Override
    public Map<String, Object> getParameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        PARAM_TOPIC, Map.of(
                                "type", "string",
                                "description", "出题范围，写清章节或知识点，会用它去知识库检索原文"),
                        PARAM_COUNT, Map.of(
                                "type", "integer",
                                "description", "题目数量，默认 5，最多 20"),
                        PARAM_TYPES, Map.of(
                                "type", "array",
                                "items", Map.of("type", "string"),
                                "description", "题型，可选 single 单选 / multi 多选 / judge 判断，不填则单选+判断"),
                        PARAM_DIFFICULTY, Map.of(
                                "type", "string",
                                "description", "难度描述，如「偏易」「中等」「偏难」")),
                "required", List.of(PARAM_TOPIC),
                "additionalProperties", false);
    }

    /**
     * 会写题库，属于写操作；但不涉及外部业务系统，所以不需要人工确认
     */
    @Override
    public boolean isReadOnly() {
        return false;
    }

    @Override
    public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
        return AgentToolBodyTracer.trace(this, param, () -> Mono.fromCallable(() -> execute(param))
                .subscribeOn(Schedulers.boundedElastic()));
    }

    private ToolResultBlock execute(ToolCallParam param) {
        String toolCallId = Optional.ofNullable(param)
                .map(ToolCallParam::getToolUseBlock)
                .map(ToolUseBlock::getId)
                .orElse(null);
        Map<String, Object> input = param == null ? null : param.getInput();
        String topic = readString(input, PARAM_TOPIC);
        if (StrUtil.isBlank(topic)) {
            return buildResult(toolCallId, "参数 topic 不能为空，请说明要针对哪部分资料出题", true);
        }
        var context = param.getRuntimeContext();
        String courseId = context == null ? null : context.get(CourseContext.RUNTIME_COURSE_ID, String.class);
        String collection = context == null ? null : context.get(CourseContext.RUNTIME_KEY, String.class);
        String owner = context == null ? UserContext.getUsername() : context.get(OWNER_CONTEXT_KEY, String.class);
        CourseContext.setScope(courseId, collection);
        try {
            ExerciseGenerationService.GenerateRequest request = new ExerciseGenerationService.GenerateRequest(
                    topic,
                    readInt(input, PARAM_COUNT),
                    readTypes(input),
                    readString(input, PARAM_DIFFICULTY),
                    StrUtil.blankToDefault(owner, "local"),
                    courseId);
            ExerciseGenerationService.GeneratedExercise result = UserContext.runAs(
                    context == null ? null : context.get(LoginUser.class), () -> generationService.generate(request));
            return buildResult(toolCallId, renderResult(result), false);
        } catch (Exception e) {
            log.error("出题工具调用失败, topic={}", topic, e);
            // 工具返回会回到模型上下文，不能把内部堆栈抛给它
            String reason = StrUtil.blankToDefault(e.getMessage(), "题目生成失败，请稍后重试");
            return buildResult(toolCallId, reason, true);
        } finally {
            CourseContext.clear();
        }
    }

    /**
     * 给模型看的是摘要，给前端看的是末尾那行标记
     */
    private String renderResult(ExerciseGenerationService.GeneratedExercise result) {
        JSONObject meta = new JSONObject()
                .set("setId", result.setId())
                .set("name", result.filename())
                .set("size", result.sizeBytes())
                .set("count", result.questionNum());
        // 没用到课程资料时必须说清楚，否则学生会把通用题当成课件重点
        String sourceNote = result.grounded()
                ? "题目依据课程资料生成。"
                : "注意：知识库里没有检索到对应资料，这份题由通用知识生成，请核对是否与课程口径一致。";
        return """
                已生成《%s》，共 %d 道题。%s
                文档已作为附件放在本条回复下方，可直接下载；题目同时进入题库，用户可在侧边栏「题库」里练习。
                %s%s]]""".formatted(result.title(), result.questionNum(), sourceNote, FILE_MARKER, meta.toString());
    }

    private String readString(Map<String, Object> input, String key) {
        if (input == null) {
            return null;
        }
        Object value = input.get(key);
        return value instanceof String text ? text.strip() : null;
    }

    private int readInt(Map<String, Object> input, String key) {
        if (input == null) {
            return 0;
        }
        Object value = input.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text && StrUtil.isNotBlank(text)) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private List<String> readTypes(Map<String, Object> input) {
        if (input == null) {
            return List.of();
        }
        Object value = input.get(PARAM_TYPES);
        List<String> types = new ArrayList<>();
        if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (item instanceof String text && StrUtil.isNotBlank(text)) {
                    types.add(text.trim());
                }
            }
        } else if (value instanceof String text && StrUtil.isNotBlank(text)) {
            for (String part : text.split("[,，、\\s]+")) {
                if (StrUtil.isNotBlank(part)) {
                    types.add(part.trim());
                }
            }
        }
        return types;
    }

    private ToolResultBlock buildResult(String toolCallId, String text, boolean isError) {
        return ToolResultBlock.builder()
                .id(toolCallId)
                .name(TOOL_NAME)
                .output(TextBlock.builder().text(StrUtil.emptyIfNull(text)).build())
                .state(isError ? ToolResultState.ERROR : ToolResultState.SUCCESS)
                .build();
    }
}
