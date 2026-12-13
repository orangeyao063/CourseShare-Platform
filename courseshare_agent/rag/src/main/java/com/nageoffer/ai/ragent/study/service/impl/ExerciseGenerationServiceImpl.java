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

package com.nageoffer.ai.ragent.study.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.nageoffer.ai.ragent.framework.convention.ChatMessage;
import com.nageoffer.ai.ragent.framework.convention.ChatRequest;
import com.nageoffer.ai.ragent.framework.convention.RetrievedChunk;
import com.nageoffer.ai.ragent.framework.exception.ServiceException;
import com.nageoffer.ai.ragent.infra.chat.LLMService;
import com.nageoffer.ai.ragent.infra.enums.Tier;
import com.nageoffer.ai.ragent.rag.core.intent.IntentResolver;
import com.nageoffer.ai.ragent.rag.core.retrieval.RetrievalEngine;
import com.nageoffer.ai.ragent.rag.core.rewrite.QueryRewriteService;
import com.nageoffer.ai.ragent.rag.core.rewrite.RewriteResult;
import com.nageoffer.ai.ragent.rag.dto.RetrievalContext;
import com.nageoffer.ai.ragent.rag.dto.SubQuestionIntent;
import com.nageoffer.ai.ragent.study.service.ExerciseGenerationService;
import com.nageoffer.ai.ragent.study.service.ExerciseService;
import com.nageoffer.ai.ragent.study.support.ExerciseJson;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 对话内出题实现
 * <p>
 * 只有一次检索 + 一次生成：用户在对话里等不了批量加工那几分钟。
 * 题目质量靠三件事兜底——检索到的原文、提示词里的「错误选项必须确实错误」、以及入库前的程序规范化。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExerciseGenerationServiceImpl implements ExerciseGenerationService {

    /**
     * 与资料加工保持一致：云端候选本机没有 Key，让路由层逐个试错会白等好几轮超时
     */
    private static final String PREFERRED_MODEL = "qwen-plus";

    private static final int MAX_COUNT = 20;

    private static final int DEFAULT_COUNT = 5;

    private static final String SYSTEM_PROMPT = """
            你是一名严谨的课程助教，只依据用户提供的原文出题。
            铁律：原文没有的内容一律不出；不确定就少出，绝不编造定义、公式或数据。
            """;

    private final LLMService llmService;
    private final ExerciseService exerciseService;
    /**
     * 只做检索，不做答案合成
     * <p>
     * 不能用 {@code KnowledgeSearchFacade.search}：它内部会再调一次模型「检索 + 合成答案」，
     * 拿回来的是一段回答而不是原文。把它当素材去出题，会出成「知识库对该问题的检索结果是什么」
     * 这种题（真踩过）。出题要的是资料原文，所以这里自己走重写 → 意图 → 检索，直接取 chunk 文本。
     */
    private final QueryRewriteService queryRewriteService;
    private final IntentResolver intentResolver;
    private final RetrievalEngine retrievalEngine;

    @Override
    public GeneratedExercise generate(GenerateRequest request) {
        if (request == null || StrUtil.isBlank(request.topic())) {
            throw new ServiceException("请先说明要针对哪部分资料出题");
        }
        String topic = request.topic().trim();
        int count = request.count() <= 0 ? DEFAULT_COUNT : Math.min(request.count(), MAX_COUNT);
        List<String> types = normalizeTypes(request.types());

        String context = retrieveContext(topic);
        // 知识库没命中不拦：用户要的是练习，不是"资料必须有"。但必须如实标记来源，
        // 否则会拿模型编的内容冒充课件内容，考试时就是错的
        boolean grounded = StrUtil.isNotBlank(context);
        if (!grounded) {
            log.info("知识库未命中，降级为通用知识出题: topic={}", StrUtil.sub(topic, 0, 40));
        }

        String raw = callModel(buildPrompt(topic, context, count, types, request.difficulty(), grounded));
        List<JSONObject> exercises = normalize(raw, count);
        if (exercises.isEmpty()) {
            throw new ServiceException("模型没有产出可用的题目，请换个范围再试");
        }

        String title = buildTitle(topic);
        JSONObject options = new JSONObject()
                .set("questionCount", count)
                .set("questionTypes", types)
                .set("difficulty", StrUtil.emptyIfNull(request.difficulty()))
                .set("source", grounded ? "knowledge_base" : "model_knowledge");
        JSONArray array = new JSONArray(exercises);
        String setId = exerciseService.saveGenerated(null, null, title, "[]",
                JSONUtil.toJsonStr(options), PREFERRED_MODEL, array, request.owner(), request.courseId());
        if (StrUtil.isBlank(setId)) {
            throw new ServiceException("题目已生成但入库失败，请重试");
        }

        String markdown = exerciseService.renderMarkdown(setId);
        String filename = title + ".md";
        log.info("对话内出题完成: setId={}, topic={}, 题量={}, 基于资料={}", setId, StrUtil.sub(topic, 0, 40), exercises.size(), grounded);
        return new GeneratedExercise(setId, title, filename, markdown,
                markdown.getBytes(java.nio.charset.StandardCharsets.UTF_8).length, exercises.size(), grounded);
    }

    /**
     * 走检索链路直接取原文片段，跳过后面的答案合成
     */
    private String retrieveContext(String topic) {
        RewriteResult rewriteResult = queryRewriteService.rewriteWithSplit(topic, List.of());
        List<SubQuestionIntent> subIntents = intentResolver.resolve(rewriteResult);
        RetrievalContext context = retrievalEngine.retrieve(subIntents);
        if (context == null || context.getIntentChunks() == null || context.getIntentChunks().isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        Set<String> seen = new LinkedHashSet<>();
        for (List<RetrievedChunk> chunks : context.getIntentChunks().values()) {
            for (RetrievedChunk chunk : chunks) {
                String text = chunk.getText();
                if (StrUtil.isBlank(text) || !seen.add(chunk.getId())) {
                    continue;
                }
                builder.append(text.trim()).append("\n\n");
            }
        }
        return builder.toString();
    }

    /**
     * 模型只认 single/multi/judge，用户说什么都归一到这三类
     */
    private List<String> normalizeTypes(List<String> types) {
        if (types == null || types.isEmpty()) {
            return List.of("single", "judge");
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String type : types) {
            String lower = StrUtil.nullToEmpty(type).trim().toLowerCase();
            switch (lower) {
                case "single", "单选" -> normalized.add("single");
                case "multi", "multiple", "多选" -> normalized.add("multi");
                case "judge", "判断", "true_false" -> normalized.add("judge");
                default -> { /* 认不出的题型直接忽略，不让模型去猜 */ }
            }
        }
        return normalized.isEmpty() ? List.of("single", "judge") : List.copyOf(normalized);
    }

    /**
     * 两种提示词：有资料时严格依据原文；没资料时退到通用知识，但禁止编具体数字与条款
     * <p>
     * 后者是刻意保留的降级路径——用户要的是练习，不是"资料必须先上传"；
     * 代价是题目可能与课程口径不符，所以必须在上层把来源如实标出来。
     */
    private String buildPrompt(String topic, String context, int count, List<String> types,
                               String difficulty, boolean grounded) {
        String typeText = switch (types.size()) {
            case 1 -> typeName(types.get(0));
            default -> "以下题型混合：" + types.stream().map(this::typeName).reduce((a, b) -> a + "、" + b).orElse("单选题");
        };
        String difficultyText = StrUtil.isBlank(difficulty) ? "中等" : difficulty.trim();
        if (!grounded) {
            return """
                    围绕「%s」出一份 %d 道题的练习。题型：%s；难度：%s。

                    要求：
                    1. 这是通用练习，不关联任何特定教材：只考该主题公认的基础概念与原理
                    2. 不要写具体教材的页码、章节号、版本号、条文编号、金额比例等只在某本书里成立的信息
                    3. 单选题给 4 个选项，**错误选项必须确实错误**，不能出现多个正确项或「以上都对」
                    4. 判断题的 options 固定为 ["对","错"]
                    5. 单选和判断题的 answer 填选项原文。多选题 type 填 multi，并用 answers 数组列出至少两项正确选项的原文，不要写 A/B/C/D
                    6. 每题给一句解析，说明判断依据
                    7. 每题用 kp 字段标注一个具体知识点：2~12 个汉字的名词短语（如「二叉树的遍历」「SQL 联表查询」）；禁止用「综合」「概述」「总结」「分析」「本质」「跨学科」这类泛词，确定不了就留空

                    只输出 JSON 数组，不要任何解释文字：
                    [{"type":"single","stem":"题干","options":["选项1","选项2"],"answer":"选项1","explanation":"依据","kp":"知识点"}]
                    """.formatted(StrUtil.sub(topic, 0, 200), count, typeText, difficultyText);
        }
        return """
                下面是课程资料中检索到的原文：
                ---
                %s
                ---

                请据此出 %d 道题，要求：
                1. 题型：%s；难度：%s
                2. 只考原文里明确写到的内容，原文没写的不要出
                3. 单选题给 4 个选项，**错误选项必须确实错误**，不能出现多个正确项或「以上都对」
                4. 判断题的 options 固定为 ["对","错"]
                5. 单选和判断题的 answer 填选项原文。多选题 type 填 multi，并用 answers 数组列出至少两项正确选项的原文，不要写 A/B/C/D
                6. 每题给一句解析，指明依据原文哪部分
                7. 每题用 kp 字段标注一个简短知识点（如「二叉树的遍历」「SQL 联表查询」），便于后续针对薄弱点辅导

                只输出 JSON 数组，不要任何解释文字：
                [{"type":"single","stem":"题干","options":["选项1","选项2"],"answer":"选项1","explanation":"依据","kp":"知识点"}]
                """.formatted(StrUtil.sub(context, 0, 15000), count, typeText, difficultyText);
    }

    private String typeName(String type) {
        return switch (type) {
            case "multi" -> "多选题";
            case "judge" -> "判断题";
            default -> "单选题";
        };
    }

    private String callModel(String userPrompt) {
        ChatRequest request = ChatRequest.builder()
                .messages(List.of(
                        new ChatMessage(ChatMessage.Role.SYSTEM, SYSTEM_PROMPT),
                        new ChatMessage(ChatMessage.Role.USER, userPrompt)))
                .temperature(0.3)
                .maxTokens(4000)
                .build();
        RuntimeException last = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                String output = llmService.chat(request, Tier.STANDARD, PREFERRED_MODEL);
                if (StrUtil.isNotBlank(output)) {
                    return output.trim();
                }
                last = new ServiceException("模型返回为空");
            } catch (RuntimeException e) {
                last = e;
                log.warn("出题模型调用失败, 第 {} 次, 原因: {}", attempt, e.getMessage());
            }
        }
        throw new ServiceException("题目生成失败：" + (last == null ? "未知原因" : last.getMessage()));
    }

    /**
     * 解析 + 规范化 + 按题干去重，最后按请求题量截断
     */
    private List<JSONObject> normalize(String raw, int count) {
        List<JSONObject> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (JSONObject candidate : ExerciseJson.parseArray(raw)) {
            JSONObject item = ExerciseJson.normalize(candidate);
            if (item == null) {
                continue;
            }
            String dedupKey = ExerciseJson.normalizeStem(item.getStr("stem"));
            if (dedupKey.isEmpty() || !seen.add(dedupKey)) {
                continue;
            }
            result.add(item);
            if (result.size() >= count) {
                break;
            }
        }
        return result;
    }

    private static final Pattern SECTION_NO = Pattern.compile("第([一二三四五六七八九十两0-9]+)(章|节|讲|单元|张)");
    private static final Pattern COUNT_WORD = Pattern.compile("[0-9一二三四五六七八九十两]+\\s*(道|个|题)");
    private static final String CN_DIGITS = "一二三四五六七八九十";

    /**
     * 套卷标题：只留范围主体，不把用户的请求原话照抄进标题。
     * <p>
     * 「根据第三张索引的内容，出三道单选题」→「第3章 索引 · 练习题」；
     * 「出5道判断题」→「练习题」。
     */
    private String buildTitle(String topic) {
        String text = StrUtil.emptyIfNull(topic);
        // 1) 只取第一句：后半句通常是数量与题型，不属于范围
        text = text.split("[，,。.；;！!？?\\n]")[0];
        // 2) 去掉请求壳
        text = text.replaceAll("^(请|麻烦|帮我|帮忙|给我|我想|想要|能不能|可以)+", "");
        text = text.replaceAll("^(根据|依据|按照|结合|围绕|针对|就)", "");
        // 3) 去掉「…的内容 / …的部分」这类尾巴
        text = text.replaceAll("(的)?(内容|部分|范围|知识点|原文|资料|课件)+$", "");
        // 4) 章节号统一成阿拉伯数字；课件场景里「第X张」按「第X章」理解
        text = normalizeSectionNo(text);
        // 5) 去掉数量词与残留的动词
        text = COUNT_WORD.matcher(text).replaceAll("");
        text = text.replaceAll("^(出|生成|做|来|写|编|再|给我|帮我)+", "");
        text = text.replaceAll("^(关于|有关|围绕|考考我)+", "");
        // 6) 去掉题型/文档类后缀
        text = text.replaceAll("(单选题|多选题|选择题|判断题|填空题|简答题|问答题|练习题|习题|题目文档|题目|试卷|文档|题)+$", "");
        // 7) 收尾：句中残留的「…的内容」与句末动词（"第5章 事务的内容出" → "第5章 事务"）
        text = text.replaceAll("(的)?(内容|部分|范围|知识点|原文)", "");
        text = text.replaceAll("(出|做|来|写|编|生成|给我|帮我)+$", "");
        text = text.replaceAll("[\\s，,。.、；;：:的]+$", "").replaceAll("\\s{2,}", " ").trim();
        if (StrUtil.isBlank(text)) {
            return "练习题";
        }
        return StrUtil.sub(text, 0, 30) + " · 练习题";
    }

    /** 第X章/节：中文数字转阿拉伯，并在单位后补一个空格便于阅读。 */
    private String normalizeSectionNo(String text) {
        Matcher matcher = SECTION_NO.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String unit = "张".equals(matcher.group(2)) ? "章" : matcher.group(2);
            matcher.appendReplacement(sb, "第" + toArabic(matcher.group(1)) + unit + " ");
        }
        matcher.appendTail(sb);
        return sb.toString().replaceAll("\\s{2,}", " ").trim();
    }

    private String toArabic(String cn) {
        if (cn.matches("\\d+")) {
            return cn;
        }
        String value = cn.replace('两', '二');
        if (value.length() == 1) {
            int idx = CN_DIGITS.indexOf(value);
            return idx >= 0 ? String.valueOf(idx + 1) : cn;
        }
        if (value.charAt(0) == '十') {
            return String.valueOf(10 + cnDigit(value.substring(1)));
        }
        int tens = cnDigit(value.substring(0, 1));
        int ones = value.length() > 2 ? cnDigit(value.substring(2)) : 0;
        return String.valueOf(tens * 10 + ones);
    }

    private int cnDigit(String text) {
        if (StrUtil.isBlank(text)) {
            return 0;
        }
        int idx = CN_DIGITS.indexOf(text.charAt(0));
        return idx >= 0 ? idx + 1 : 0;
    }
}
