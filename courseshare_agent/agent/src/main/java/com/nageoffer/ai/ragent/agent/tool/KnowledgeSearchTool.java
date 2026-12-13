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

import com.nageoffer.ai.ragent.framework.context.LoginUser;
import com.nageoffer.ai.ragent.framework.context.UserContext;

import cn.hutool.core.util.StrUtil;
import com.nageoffer.ai.ragent.agent.trace.AgentToolBodyTracer;
import com.nageoffer.ai.ragent.framework.cancellation.TaskCancellation;
import com.nageoffer.ai.ragent.rag.service.KnowledgeSearchFacade;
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

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 知识库检索工具：RAG 管线在 Agent 模式下的唯一入口，描述由当前 Agent 的提示词槽位提供
 */
@Slf4j
@RequiredArgsConstructor
public class KnowledgeSearchTool implements AgentTool {

    public static final String TOOL_NAME = "search_knowledge";
    public static final String DISPLAY_NAME = "知识库检索";

    private static final String QUERY_PARAM = "query";
    private static final String QUERY_DESCRIPTION = "用于检索知识库的完整独立问题";
    private static final String SEARCH_ERROR_MESSAGE = "知识库检索异常，请稍后重试";
    private static final String INTERRUPTED_MESSAGE = "用户已停止，本次知识检索未完成";

    private final String description;
    private final KnowledgeSearchFacade knowledgeSearchFacade;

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
                        QUERY_PARAM, Map.of(
                                "type", "string",
                                "description", QUERY_DESCRIPTION)),
                "required", List.of(QUERY_PARAM),
                "additionalProperties", false);
    }

    @Override
    public boolean isReadOnly() {
        return true;
    }

    @Override
    public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
        return AgentToolBodyTracer.trace(this, param, () -> Mono.fromCallable(() -> execute(param))
                .subscribeOn(Schedulers.boundedElastic()));
    }

    private ToolResultBlock execute(ToolCallParam param) {
        if (param == null) {
            return buildResult(null, "工具调用参数不能为空", true);
        }
        String toolCallId = Optional.ofNullable(param.getToolUseBlock())
                .map(ToolUseBlock::getId)
                .orElse(null);
        Optional<String> query = Optional.ofNullable(param.getInput())
                .map(input -> input.get(QUERY_PARAM))
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .map(String::strip)
                .filter(StrUtil::isNotBlank);
        if (query.isEmpty()) {
            return buildResult(toolCallId, "工具参数 query 不能为空", true);
        }
        String normalizedQuery = query.get();
        // 工具跑在 AgentScope 自己的线程池上，TTL 到不了这里，只能从运行上下文取
        String courseCollection = resolveCourseCollection(param);
        com.nageoffer.ai.ragent.framework.context.CourseContext.setCollection(courseCollection);
        try {
            // 用原文检索：facade.search() 内部会再调一次 LLM 合成答案，出处会在那一跳被改写
            var context = param.getRuntimeContext();
            String result = UserContext.runAs(context == null ? null : context.get(LoginUser.class),
                    () -> knowledgeSearchFacade.retrieveRaw(normalizedQuery));
            // RAG 逐层降级，取消到这里多半不是异常而是一份空结果，只在 catch 里判会漏掉
            if (TaskCancellation.isCancelled()) {
                return buildInterrupted(toolCallId);
            }
            if (StrUtil.isBlank(result)) {
                log.warn("知识库检索未返回有效内容, toolCallId: {}", toolCallId);
                return buildResult(toolCallId, SEARCH_ERROR_MESSAGE, true);
            }
            return buildResult(toolCallId, result, false);
        } catch (Exception e) {
            if (TaskCancellation.isCancellation(e)) {
                return buildInterrupted(toolCallId);
            }
            log.error("知识库检索工具调用异常, toolCallId: {}", toolCallId, e);
            // 工具返回会重新进入模型上下文，不得暴露异常中的内部地址、SQL 或凭据等细节
            return buildResult(toolCallId, SEARCH_ERROR_MESSAGE, true);
        } finally {
            // 工具线程受 Reactor boundedElastic 调度会复用，必须清理以免课程集合串到别的请求
            com.nageoffer.ai.ragent.framework.context.CourseContext.clear();
        }
    }


    /**
     * 从运行上下文取本次请求限定的课程集合
     * <p>
     * AgentScope 的工具线程既不是 Reactor 也不受 TtlExecutors 管辖，
     * TransmittableThreadLocal 到这一层已经是空的，所以入口处把它放进了 RuntimeContext。
     */
    private String resolveCourseCollection(ToolCallParam param) {
        if (param == null || param.getRuntimeContext() == null) {
            return null;
        }
        return param.getRuntimeContext()
                .get(com.nageoffer.ai.ragent.framework.context.CourseContext.RUNTIME_KEY, String.class);
    }

    private ToolResultBlock buildResult(String toolCallId, String text, boolean isError) {
        return ToolResultBlock.builder()
                .id(toolCallId)
                .name(TOOL_NAME)
                .output(TextBlock.builder().text(StrUtil.emptyIfNull(text)).build())
                .state(isError ? ToolResultState.ERROR : ToolResultState.SUCCESS)
                .build();
    }

    /**
     * 取消不能报成 ERROR：模型见到失败会在下一轮重试检索，而用户已经喊停
     */
    private ToolResultBlock buildInterrupted(String toolCallId) {
        log.debug("知识库检索被取消, toolCallId: {}", toolCallId);
        return ToolResultBlock.builder()
                .id(toolCallId)
                .name(TOOL_NAME)
                .output(TextBlock.builder().text(INTERRUPTED_MESSAGE).build())
                .state(ToolResultState.INTERRUPTED)
                .build();
    }
}
