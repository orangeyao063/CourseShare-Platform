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

package com.nageoffer.ai.ragent.rag.service;

import com.nageoffer.ai.ragent.framework.convention.ChatMessage;
import com.nageoffer.ai.ragent.framework.convention.ChatRequest;
import com.nageoffer.ai.ragent.infra.chat.LLMService;
import com.nageoffer.ai.ragent.rag.core.guidance.GuidanceDecision;
import com.nageoffer.ai.ragent.rag.core.guidance.IntentGuidanceService;
import com.nageoffer.ai.ragent.rag.core.intent.IntentResolver;
import com.nageoffer.ai.ragent.rag.core.prompt.PromptContext;
import com.nageoffer.ai.ragent.rag.core.prompt.RAGPromptService;
import com.nageoffer.ai.ragent.rag.core.retrieval.RetrievalEngine;
import com.nageoffer.ai.ragent.rag.core.rewrite.QueryRewriteService;
import com.nageoffer.ai.ragent.rag.core.rewrite.RewriteResult;
import com.nageoffer.ai.ragent.rag.core.source.CitationContextEnricher;
import com.nageoffer.ai.ragent.rag.dto.RetrievalContext;
import com.nageoffer.ai.ragent.rag.dto.SubQuestionIntent;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 知识检索门面：Agent 模式下 rag 对外的唯一检索窄口
 * 改写 -> KB 意图解析 -> 歧义引导 -> 多通道检索 -> KB_ANSWER 合成，返回可直接引用的答案文本
 * 引用/来源装配定死不走，与 rag.citation.enabled 无关
 * 不带任何会话历史：主 Agent 已消解过指代，合成阶段也只依据本次证据
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeSearchFacade {

    private static final String EMPTY_RESULT = "未在知识库中检索到与该问题相关的内容。";

    private final QueryRewriteService queryRewriteService;
    private final IntentResolver intentResolver;
    private final IntentGuidanceService guidanceService;
    private final RetrievalEngine retrievalEngine;
    private final CitationContextEnricher citationContextEnricher;
    private final RAGPromptService promptService;
    private final LLMService llmService;

    /**
     * 检索并合成答案，供主 Agent 的 search_knowledge 工具调用
     */

    /**
     * 只检索、不生成：返回带来源标注的原文片段。
     * <p>
     * 与 {@link #search(String)} 的区别很关键——search() 内部会再跑一次 LLM 把证据"合成"成一段答案，
     * 出处就是在那一跳被改写的（模型会自己编章节号）。当调用方本身就是 Agent、还要基于结果再生成时，
     * 用它等于让出处被改写两次。所以要溯源就必须拿原文。
     * <p>
     * 返回格式：每条证据前面标上「文档名 · 第 N 段」，模型照着抄即可，不必自己推断章节。
     */
    public String retrieveRaw(String query) {
        RewriteResult rewriteResult = queryRewriteService.rewriteWithSplit(query, List.of());
        List<SubQuestionIntent> subIntents = intentResolver.resolve(rewriteResult);
        RetrievalContext retrievalCtx = retrievalEngine.retrieve(subIntents);
        if (!retrievalCtx.hasKb()) {
            return EMPTY_RESULT;
        }
        return formatWithSource(retrievalCtx.getIntentChunks());
    }

    /**
     * 把检索片段拼成「来源 + 原文」，去重后返回
     */
    private String formatWithSource(java.util.Map<String, List<com.nageoffer.ai.ragent.framework.convention.RetrievedChunk>> intentChunks) {
        if (intentChunks == null || intentChunks.isEmpty()) {
            return EMPTY_RESULT;
        }
        StringBuilder builder = new StringBuilder();
        builder.append("以下是本课资料的原文片段。引用时请直接使用标注里的文档名，不要自行改写或推断章节号。\n\n");
        int index = 0;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (List<com.nageoffer.ai.ragent.framework.convention.RetrievedChunk> chunks : intentChunks.values()) {
            for (com.nageoffer.ai.ragent.framework.convention.RetrievedChunk chunk : chunks) {
                if (chunk == null || StrUtil.isBlank(chunk.getText())) {
                    continue;
                }
                if (chunk.getId() != null && !seen.add(chunk.getId())) {
                    continue;
                }
                builder.append("【来源").append(++index).append("】《")
                        .append(StrUtil.blankToDefault(chunk.getDocName(), "本课资料")).append("》");
                if (chunk.getChunkIndex() != null) {
                    builder.append(" · 第").append(chunk.getChunkIndex() + 1).append("段");
                }
                builder.append("\n").append(chunk.getText().trim()).append("\n\n");
            }
        }
        return builder.toString().trim();
    }

    public String search(String query) {
        // 不喂历史：主 Agent 手握完整对话，传进来的已是消解过、且被它有意收窄的查询
        RewriteResult rewriteResult = queryRewriteService.rewriteWithSplit(query, List.of());
        List<SubQuestionIntent> subIntents = intentResolver.resolve(rewriteResult);

        GuidanceDecision guidance = guidanceService.detectAmbiguity(
                rewriteResult.rewrittenQuestion(), subIntents);
        if (guidance.isPrompt()) {
            log.info("Agent 知识库检索命中歧义引导，跳过检索与答案合成, question={}",
                    rewriteResult.rewrittenQuestion());
            return guidance.getPrompt();
        }

        RetrievalContext retrievalCtx = retrievalEngine.retrieve(subIntents);
        if (!retrievalCtx.hasKb()) {
            return EMPTY_RESULT;
        }

        // 工具不渲染角标，但内部 docId 一定要抹掉，否则会随工具结果漏进主 Agent 的可见文本
        String kbContext = citationContextEnricher.stripDocIdAnchors(retrievalCtx.getKbContext());

        PromptContext promptContext = PromptContext.builder()
                .kbContext(kbContext)
                .kbIntents(intentResolver.mergeKbIntents(subIntents))
                .eligibleIntentIds(retrievalCtx.getEligibleIntentIds())
                .build();
        List<ChatMessage> messages = promptService.buildStructuredMessages(
                promptContext, List.of(), rewriteResult.rewrittenQuestion(), rewriteResult.subQuestions(), false);

        return llmService.chat(ChatRequest.builder()
                .messages(messages)
                .temperature(0D)
                .topP(1D)
                .thinking(false)
                .build());
    }
}
