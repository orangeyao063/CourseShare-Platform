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

import com.nageoffer.ai.ragent.infra.vlm.VlmService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 视觉问答：把"课件图片 + 本课资料"一起交给视觉语言模型（VLM）作答
 * <p>
 * 设计取舍：不把图片塞进通用 Agent 链路（通用主模型 qwen-plus 是纯文本、看不了图），
 * 而是单独走 VLM 通道。课程资料通过 {@link KnowledgeSearchFacade#retrieveRaw(String)} 取原文，
 * 已经带真实文档名标注，喂给 VLM 当上下文即可，无需再让 Agent 跑工具。
 * <p>
 * 课程隔离复用 {@code CourseContext}：调用方（Controller）在 Tomcat 线程上已 set 好 collection，
 * 本方法同步执行在同一线程，{@code retrieveRaw} 能直接读到，无需 RuntimeContext 那套跨线程搬运。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VisionQaService {

    private final VlmService vlmService;
    private final KnowledgeSearchFacade knowledgeSearchFacade;

    /**
     * 结合课件图片与课程资料回答学生问题
     *
     * @param image        课件图片字节
     * @param mime         图片 MIME，如 image/png
     * @param question     学生问题
     * @return 面向学生的自然语言回答
     */
    public String answer(byte[] image, String mime, String question, boolean searchCourseMaterials) {
        String ragContext = searchCourseMaterials ? safeRetrieve(question) : "";
        String prompt = buildPrompt(question, ragContext);
        return vlmService.describeImage(image, normalizeMime(mime), prompt, 2048);
    }

    private String safeRetrieve(String question) {
        try {
            return knowledgeSearchFacade.retrieveRaw(question);
        } catch (Exception e) {
            log.warn("[视觉问答] 检索课程资料失败，使用图片回答", e);
            return "";
        }
    }

    private String buildPrompt(String question, String ragContext) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个课程助教，正在帮助学生理解课件内容。\n");
        sb.append("请结合下方【课程资料】和【课件图片】回答学生的问题。\n");
        sb.append("若课程资料中有相关内容，优先依据资料作答，并说明内容出自哪份资料（资料已标注文档名，照实引用，不要编造章节号）；\n");
        sb.append("若资料里没有，则仅依据图片内容回答。回答要简洁、面向学生。\n\n");
        if (ragContext != null && !ragContext.isBlank()) {
            sb.append("【课程资料】\n").append(ragContext).append("\n\n");
        }
        sb.append("【学生问题】").append(question);
        return sb.toString();
    }

    private String normalizeMime(String mime) {
        if (mime == null || mime.isBlank()) {
            return "image/png";
        }
        return mime;
    }
}
