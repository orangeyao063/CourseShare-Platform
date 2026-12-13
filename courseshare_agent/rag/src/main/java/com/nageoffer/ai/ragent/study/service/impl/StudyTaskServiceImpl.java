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

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.convention.ChatMessage;
import com.nageoffer.ai.ragent.framework.convention.ChatRequest;
import com.nageoffer.ai.ragent.framework.exception.ServiceException;
import com.nageoffer.ai.ragent.infra.chat.LLMService;
import com.nageoffer.ai.ragent.infra.enums.Tier;
import com.nageoffer.ai.ragent.knowledge.dao.entity.KnowledgeChunkDO;
import com.nageoffer.ai.ragent.knowledge.dao.entity.KnowledgeDocumentDO;
import com.nageoffer.ai.ragent.knowledge.dao.mapper.KnowledgeChunkMapper;
import com.nageoffer.ai.ragent.knowledge.dao.mapper.KnowledgeDocumentMapper;
import com.nageoffer.ai.ragent.study.controller.request.StudyTaskCreateRequest;
import com.nageoffer.ai.ragent.study.dao.entity.StudyTaskDO;
import com.nageoffer.ai.ragent.study.dao.mapper.StudyTaskMapper;
import com.nageoffer.ai.ragent.study.enums.StudyAction;
import com.nageoffer.ai.ragent.study.service.ExerciseService;
import com.nageoffer.ai.ragent.study.service.StudyTaskService;
import com.nageoffer.ai.ragent.study.support.ExerciseJson;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 资料加工执行器
 * <p>
 * 核心约束：本地 qwen3:8b 只有 8K 上下文，一份几十页的资料远超窗口，因此不能「整份丢给模型」。
 * 管线固定为 map-reduce：
 * <ol>
 *   <li>按字符预算把分块切成若干段（段内标注来源资料），逐段让模型提炼；</li>
 *   <li>提炼结果按 {@link #REDUCE_FANIN} 一路树形归并，直到剩一份；</li>
 *   <li>练习题不做归并改写，直接拼接后由程序去重——让模型再总结一遍只会丢题和改错答案。</li>
 * </ol>
 * 单线程执行：一块 GPU 上并发的多个 8B 请求只会互相抢显存，串行反而更快也更稳。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StudyTaskServiceImpl implements StudyTaskService {

    /**
     * 单段字符预算。中文约 1 字 1 token，8K 窗口要同时容纳提示词、原文和输出，3.5K 留足余量
     */
    private static final int SEGMENT_CHARS = 3500;

    /**
     * 单个分块超长时的截断上限，防止一个巨型表格撑爆窗口
     */
    private static final int MAX_BLOCK_CHARS = 4000;

    /**
     * 树形归并每次合并几份
     */
    private static final int REDUCE_FANIN = 5;

    /**
     * 产出长度上限，防止模型失控写几万字塞满数据库
     */
    private static final int MAX_RESULT_CHARS = 60000;

    private static final int MAX_ERROR_CHARS = 500;

    /**
     * 指定模型而不走档位轮询：出题是长输出任务，让它在前几个候选上试错会白等好几轮超时。
     * 换成本地 qwen3-local 只需改这一行（配合 ai.chat.candidates 里保留该候选）。
     */
    private static final String PREFERRED_MODEL = "qwen-plus";

    private static final String SYSTEM_PROMPT = """
            你是一名严谨的课程助教，只依据用户提供的原文工作。
            铁律：原文没有的内容一律不写；不确定就少写，绝不编造定义、公式或数据。
            """;


    private final StudyTaskMapper taskMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeDocumentMapper documentMapper;
    private final LLMService llmService;
    private final ExerciseService exerciseService;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "study-task-worker");
        thread.setDaemon(true);
        return thread;
    });

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    @Override
    public String create(StudyTaskCreateRequest request) {
        if (request == null || CollUtil.isEmpty(request.getDocIds())) {
            throw new ServiceException("请至少选择一份资料");
        }
        StudyAction action = StudyAction.of(request.getAction());
        if (action == null) {
            throw new ServiceException("不支持的动作：" + request.getAction());
        }
        List<String> docIds = request.getDocIds().stream()
                .filter(StrUtil::isNotBlank)
                .distinct()
                .toList();
        if (docIds.isEmpty()) {
            throw new ServiceException("请至少选择一份资料");
        }

        List<KnowledgeDocumentDO> documents = documentMapper.selectBatchIds(docIds);
        if (CollUtil.isEmpty(documents)) {
            throw new ServiceException("所选资料不存在，请刷新后重试");
        }

        String title = StrUtil.isNotBlank(request.getTitle())
                ? request.getTitle().trim()
                : buildDefaultTitle(documents, action);

        StudyTaskDO task = StudyTaskDO.builder()
                .title(StrUtil.sub(title, 0, 190))
                .action(action.getCode())
                .docIds(JSONUtil.toJsonStr(docIds))
                .options(JSONUtil.toJsonStr(buildOptions(request)))
                .status("PENDING")
                .totalSegments(0)
                .doneSegments(0)
                .model(PREFERRED_MODEL)
                // 归属必须落到真实用户：原来写死 "local"，导致任何人都能看到别人的任务产出
                .createdBy(StrUtil.blankToDefault(UserContext.getUsername(), "local"))
                .createTime(new Date())
                .updateTime(new Date())
                .deleted(0)
                .build();
        taskMapper.insert(task);

        String taskId = task.getId();
        executor.submit(() -> run(taskId));
        log.info("资料加工任务已提交, taskId={}, action={}, docs={}", taskId, action.getCode(), docIds.size());
        return taskId;
    }

    @Override
    public StudyTaskDO queryById(String id) {
        StudyTaskDO task = taskMapper.selectById(id);
        if (task == null) {
            throw new ServiceException("任务不存在");
        }
        return task;
    }

    @Override
    public List<StudyTaskDO> listRecent(int limit) {
        int size = limit <= 0 || limit > 100 ? 20 : limit;
        LambdaQueryWrapper<StudyTaskDO> wrapper = new LambdaQueryWrapper<StudyTaskDO>()
                .orderByDesc(StudyTaskDO::getCreateTime)
                .last("limit " + size);
        // 普通用户只能看到自己提交的任务，管理员看全部
        if (!UserContext.isAdmin()) {
            wrapper.eq(StudyTaskDO::getCreatedBy, StrUtil.blankToDefault(UserContext.getUsername(), "local"));
        }
        return taskMapper.selectList(wrapper);
    }

    @Override
    public void retry(String id) {
        StudyTaskDO task = queryById(id);
        if ("RUNNING".equals(task.getStatus())) {
            throw new ServiceException("任务正在执行中，请等待完成或稍后再试");
        }
        StudyTaskDO reset = StudyTaskDO.builder()
                .id(id)
                .status("PENDING")
                .doneSegments(0)
                .errorMsg("")
                .updateTime(new Date())
                .build();
        taskMapper.updateById(reset);
        executor.submit(() -> run(id));
    }

    private void run(String taskId) {
        long startedAt = System.currentTimeMillis();
        try {
            StudyTaskDO task = taskMapper.selectById(taskId);
            if (task == null) {
                return;
            }
            markRunning(taskId);

            StudyAction action = StudyAction.of(task.getAction());
            JSONObject options = parseOptions(task.getOptions());
            List<String> docIds = parseDocIds(task.getDocIds());

            Map<String, String> nameById = loadDocumentNames(docIds);
            List<KnowledgeChunkDO> chunks = loadChunks(docIds);
            if (CollUtil.isEmpty(chunks)) {
                throw new ServiceException("所选资料还没有分块内容，请先在知识库中完成分块");
            }

            List<Segment> segments = packSegments(chunks, nameById);
            markTotal(taskId, segments.size());
            log.info("资料加工开始, taskId={}, 分段数={}, 分块数={}", taskId, segments.size(), chunks.size());

            String docNames = String.join("、", nameById.values());
            List<String> partials = new ArrayList<>(segments.size());
            for (int i = 0; i < segments.size(); i++) {
                String partial = callModel(buildMapPrompt(action, segments.get(i).text(), i + 1, segments.size(), options));
                partials.add(partial);
                markProgress(taskId, i + 1);
            }

            String result = switch (action) {
                case EXERCISE -> mergeExercises(partials, options);
                case SUMMARIZE -> assembleSummary(segments, partials);
                case REWRITE -> treeReduce(action, partials, docNames, options);
            };

            // 练习题额外落成结构化题库：出题成功但写库失败不能牵连任务状态，内部已吞异常
            if (action == StudyAction.EXERCISE) {
                exerciseService.saveFromTask(task, JSONUtil.parseArray(result));
            }

            markSuccess(taskId, result, System.currentTimeMillis() - startedAt);
            log.info("资料加工完成, taskId={}, 耗时={}ms, 产出={}字",
                    taskId, System.currentTimeMillis() - startedAt, StrUtil.length(result));
        } catch (Exception e) {
            log.error("资料加工失败, taskId={}", taskId, e);
            markFailed(taskId, e);
        }
    }

    private Map<String, String> loadDocumentNames(List<String> docIds) {
        Map<String, String> nameById = new LinkedHashMap<>();
        List<KnowledgeDocumentDO> documents = documentMapper.selectBatchIds(docIds);
        if (documents != null) {
            for (KnowledgeDocumentDO document : documents) {
                nameById.put(document.getId(), StrUtil.blankToDefault(document.getDocName(), document.getId()));
            }
        }
        return nameById;
    }

    private List<KnowledgeChunkDO> loadChunks(List<String> docIds) {
        LambdaQueryWrapper<KnowledgeChunkDO> wrapper = new LambdaQueryWrapper<KnowledgeChunkDO>()
                .in(KnowledgeChunkDO::getDocId, docIds)
                .eq(KnowledgeChunkDO::getEnabled, 1)
                .orderByAsc(KnowledgeChunkDO::getDocId)
                .orderByAsc(KnowledgeChunkDO::getChunkIndex);
        return chunkMapper.selectList(wrapper);
    }

    /**
     * 把分块按字符预算打包成段，每块带上来源资料名——归并阶段才知道这段来自哪份材料
     * <p>
     * 段同时记录来源资料名，总结阶段要用它做分节标题：模型做的全局归并会漏掉整章内容，
     * 无损展示必须靠程序保留段与资料的对应关系。
     */
    private List<Segment> packSegments(List<KnowledgeChunkDO> chunks, Map<String, String> nameById) {
        List<Segment> segments = new ArrayList<>();
        StringBuilder buffer = new StringBuilder(SEGMENT_CHARS + 512);
        Set<String> labels = new LinkedHashSet<>();
        String currentDoc = null;
        for (KnowledgeChunkDO chunk : chunks) {
            String text = StrUtil.trimToEmpty(chunk.getContent());
            if (text.isEmpty()) {
                continue;
            }
            String docName = nameById.getOrDefault(chunk.getDocId(), chunk.getDocId());
            if (text.length() > MAX_BLOCK_CHARS) {
                text = StrUtil.sub(text, 0, MAX_BLOCK_CHARS);
            }
            String block = "【资料：" + docName + "】\n" + text + "\n\n";
            // 资料切换即切段：同段混装多份资料时，模型提炼会明显偏向靠前那份，后面的要点被压缩掉
            if (currentDoc != null && !currentDoc.equals(docName) && buffer.length() > 0) {
                segments.add(new Segment(buffer.toString().trim(), String.join("、", labels)));
                buffer.setLength(0);
                labels.clear();
            }
            if (buffer.length() > 0 && buffer.length() + block.length() > SEGMENT_CHARS) {
                segments.add(new Segment(buffer.toString().trim(), String.join("、", labels)));
                buffer.setLength(0);
                labels.clear();
            }
            currentDoc = docName;
            labels.add(docName);
            buffer.append(block);
        }
        if (buffer.length() > 0) {
            segments.add(new Segment(buffer.toString().trim(), String.join("、", labels)));
        }
        return segments;
    }

    /**
     * 一个待提炼的段：正文 + 该段覆盖的资料名
     */
    private record Segment(String text, String label) {
    }

    private String buildMapPrompt(StudyAction action, String segment, int index, int total, JSONObject options) {
        String position = "第 " + index + " / " + total + " 段";
        if (action == StudyAction.EXERCISE) {
            int totalQuestions = options.getInt("questionCount", 10);
            int perSegment = Math.max(1, (int) Math.ceil((double) totalQuestions / Math.max(1, total)) + 1);
            String types = describeQuestionTypes(options.getJSONArray("questionTypes"));
            String difficulty = describeDifficulty(options.getStr("difficulty"));
            String requirement = StrUtil.blankToDefault(options.getStr("requirement"), "无");
            return """
                    以下是课程资料的%s。请基于这段原文出 %d 道%s题，难度%s。
                    原文：
                    ---
                    %s
                    ---
                    出题要求：
                    1. 每题必须能仅凭上面这段原文作答，不得依赖原文之外的知识；
                    2. 选择题给 4 个选项且只有一个正确，选项之间不得重复或近似；选项只写内容，不要加 A. B. 前缀；
                    3. 判断题的 options 固定为 ["对","错"]，answer 填 "对" 或 "错"；
                    4. 单选和判断题的 answer 填选项原文。多选题 type 填 multi，并用 answers 数组列出至少两项正确选项的原文，不要写 A/B；
                    5. 每题写 1-2 句解析，解析要指出原文依据；
                    6. 如果这段是目录、图表标题等无实质内容的部分，输出 []。
                    额外要求：%s
                    只输出 JSON 数组，不要解释文字，不要 markdown 代码块，格式：
                    [{"type":"single","stem":"题干","options":["选项内容1","选项内容2","选项内容3","选项内容4"],"answer":"选项内容1","explanation":"解析"}]
                    """.formatted(position, perSegment, types, difficulty, StrUtil.sub(segment, 0, SEGMENT_CHARS), requirement);
        }

        String requirement = StrUtil.blankToDefault(options.getStr("requirement"), "无");
        return """
                以下是课程资料的%s。请提炼这段原文的核心内容。
                原文：
                ---
                %s
                ---
                要求：
                1. 只写原文里确实有的内容，不补充、不推断；
                2. 保留定义、公式、结论、关键数字和术语原文；
                3. 用 3-6 条短句，每条独立成行，以「- 」开头；
                4. 若这段是目录、页眉或图表标题等无实质内容的部分，只输出「（本段无实质内容）」。
                额外要求：%s
                """.formatted(position, StrUtil.sub(segment, 0, SEGMENT_CHARS), requirement);
    }

    private String buildReducePrompt(StudyAction action, List<String> partials, String docNames) {
        String merged = String.join("\n\n---\n\n", partials);
        if (action == StudyAction.REWRITE) {
            return """
                    下面是从《%s》各段提炼出的要点，请把要点扩写成一份可直接阅读的学习资料。
                    要点：
                    ---
                    %s
                    ---
                    要求：
                    1. 按主题分节，每节以「## 标题」开头；
                    2. 每节先给结论或定义，再展开解释，语言平实、面向初学者；
                    3. 只使用上面给出的信息，不引入要点之外的新知识；
                    4. 术语和数字保持原样；
                    5. 全文控制在 1500 字以内。
                    """.formatted(StrUtil.sub(docNames, 0, 60), StrUtil.sub(merged, 0, SEGMENT_CHARS));
        }
        return """
                下面是从《%s》各段提炼出的要点，请合并成一份结构化总结。
                要点：
                ---
                %s
                ---
                要求：
                1. 按主题分节，每节以「## 小节名」开头；
                2. 每节 2-4 句话，合并重复内容，不要逐条罗列原文句子；
                3. 只使用上面给的信息，不新增内容；
                4. 结尾加一节「## 重点速记」，用不超过 5 条短句概括。
                """.formatted(StrUtil.sub(docNames, 0, 60), StrUtil.sub(merged, 0, SEGMENT_CHARS));
    }

    /**
     * 总结采用「无损要点 + 全局速记」，不让模型再做一次归并
     * <p>
     * 实测 8B 归并长输入时会整段丢内容（三章资料里「栈与队列」整章消失），
     * 因此主体由程序按段保留，模型只负责写末尾那段短的速记。
     */
    private String assembleSummary(List<Segment> segments, List<String> partials) {
        StringBuilder builder = new StringBuilder(4096);
        builder.append("## 分节要点\n\n");
        for (int i = 0; i < partials.size(); i++) {
            String label = i < segments.size() ? segments.get(i).label() : "资料";
            builder.append("### ").append(i + 1).append(". ")
                    .append(StrUtil.blankToDefault(label, "资料"))
                    .append("\n\n")
                    .append(partials.get(i).trim())
                    .append("\n\n");
        }
        try {
            builder.append("## 重点速记\n\n").append(buildRecap(partials)).append("\n");
        } catch (Exception e) {
            log.warn("生成重点速记失败，保留分节要点", e);
        }
        return limit(builder.toString());
    }

    private String buildRecap(List<String> partials) {
        String compact = partials.stream()
                .map(partial -> StrUtil.sub(partial, 0, 600))
                .collect(Collectors.joining("\n---\n"));
        String prompt = """
                下面是一批课程资料各部分提炼出的要点，请据此写「重点速记」。
                要点：
                ---
                %s
                ---
                要求：
                1. 用 5-8 条短句，每条以「- 」开头，每条不超过 40 字；
                2. 必须覆盖上面每一个部分，不许只讲其中一部分；
                3. 只使用给出的要点，不新增内容。
                """.formatted(StrUtil.sub(compact, 0, SEGMENT_CHARS));
        return callModel(prompt);
    }

    /**
     * 树形归并：一批中间结果再喂一次模型，直到只剩一份
     */
    private String treeReduce(StudyAction action, List<String> partials, String docNames, JSONObject options) {
        if (partials.isEmpty()) {
            throw new ServiceException("模型没有返回任何内容");
        }
        List<String> level = new ArrayList<>(partials);
        while (level.size() > 1) {
            List<String> next = new ArrayList<>((level.size() + REDUCE_FANIN - 1) / REDUCE_FANIN);
            for (int i = 0; i < level.size(); i += REDUCE_FANIN) {
                List<String> group = level.subList(i, Math.min(i + REDUCE_FANIN, level.size()));
                next.add(callModel(buildReducePrompt(action, group, docNames)));
            }
            level = next;
        }
        String single = level.get(0);
        // 生成资料不能只出要点：单段时没有经过循环，必须再扩写一次，否则用户拿到的是提炼清单而非讲义
        if (action == StudyAction.REWRITE && partials.size() == 1) {
            return limit(callModel(buildReducePrompt(action, List.of(single), docNames)));
        }
        return limit(single);
    }

    /**
     * 练习题只拼接不去重写：让模型再总结一遍会丢题、改错答案
     */
    private String mergeExercises(List<String> partials, JSONObject options) {
        List<JSONObject> merged = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String partial : partials) {
            for (JSONObject raw : ExerciseJson.parseArray(partial)) {
                JSONObject item = ExerciseJson.normalize(raw);
                if (item == null) {
                    continue;
                }
                String stem = ExerciseJson.normalizeStem(item.getStr("stem"));
                if (stem.isEmpty() || !seen.add(stem)) {
                    continue;
                }
                merged.add(item);
            }
        }
        if (merged.isEmpty()) {
            throw new ServiceException("模型没有产出有效题目，请重试或换一份资料");
        }
        int limit = options.getInt("questionCount", 10);
        if (limit > 0 && merged.size() > limit) {
            merged = merged.subList(0, limit);
        }
        return limit(JSONUtil.toJsonPrettyStr(merged));
    }

    private String callModel(String userPrompt) {
        ChatRequest request = ChatRequest.builder()
                .messages(List.of(
                        new ChatMessage(ChatMessage.Role.SYSTEM, SYSTEM_PROMPT),
                        new ChatMessage(ChatMessage.Role.USER, userPrompt)))
                .temperature(0.3)
                .maxTokens(2000)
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
                log.warn("模型调用失败, 第 {} 次, 原因: {}", attempt, e.getMessage());
            }
        }
        throw Objects.requireNonNullElseGet(last, () -> new ServiceException("模型调用失败"));
    }

    private JSONObject buildOptions(StudyTaskCreateRequest request) {
        JSONObject options = new JSONObject();
        options.set("questionCount", request.getQuestionCount() == null || request.getQuestionCount() <= 0
                ? 10 : Math.min(request.getQuestionCount(), 100));
        List<String> types = request.getQuestionTypes();
        options.set("questionTypes", CollUtil.isEmpty(types) ? List.of("single") : types);
        options.set("difficulty", StrUtil.blankToDefault(request.getDifficulty(), "medium"));
        options.set("requirement", StrUtil.blankToDefault(request.getRequirement(), ""));
        return options;
    }

    private JSONObject parseOptions(String raw) {
        if (StrUtil.isBlank(raw)) {
            return new JSONObject();
        }
        try {
            return JSONUtil.parseObj(raw);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private List<String> parseDocIds(String raw) {
        if (StrUtil.isBlank(raw)) {
            return List.of();
        }
        try {
            JSONArray array = JSONUtil.parseArray(raw);
            return array.toList(String.class);
        } catch (Exception e) {
            return List.of();
        }
    }

    private String describeQuestionTypes(JSONArray types) {
        if (types == null || types.isEmpty()) {
            return "单选";
        }
        List<String> names = new ArrayList<>(types.size());
        for (Object type : types) {
            String value = String.valueOf(type);
            names.add(switch (value) {
                case "multiple" -> "多选";
                case "judge" -> "判断";
                case "short" -> "简答";
                default -> "单选";
            });
        }
        return String.join("、", names);
    }

    private String describeDifficulty(String difficulty) {
        return switch (StrUtil.blankToDefault(difficulty, "medium")) {
            case "easy" -> "偏易（识记与理解）";
            case "hard" -> "偏难（综合与辨析）";
            default -> "中等（理解与应用）";
        };
    }

    private String buildDefaultTitle(List<KnowledgeDocumentDO> documents, StudyAction action) {
        String first = StrUtil.blankToDefault(documents.get(0).getDocName(), "资料");
        String prefix = documents.size() > 1
                ? StrUtil.sub(first, 0, 30) + " 等 " + documents.size() + " 份"
                : StrUtil.sub(first, 0, 40);
        return prefix + " · " + action.getDisplayName();
    }

    private String limit(String text) {
        if (text == null) {
            return "";
        }
        return StrUtil.length(text) > MAX_RESULT_CHARS ? StrUtil.sub(text, 0, MAX_RESULT_CHARS) : text;
    }

    private void markRunning(String taskId) {
        taskMapper.updateById(StudyTaskDO.builder()
                .id(taskId).status("RUNNING").doneSegments(0).updateTime(new Date()).build());
    }

    private void markTotal(String taskId, int total) {
        taskMapper.updateById(StudyTaskDO.builder()
                .id(taskId).totalSegments(total).updateTime(new Date()).build());
    }

    private void markProgress(String taskId, int done) {
        taskMapper.updateById(StudyTaskDO.builder()
                .id(taskId).doneSegments(done).updateTime(new Date()).build());
    }

    private void markSuccess(String taskId, String result, long durationMs) {
        taskMapper.updateById(StudyTaskDO.builder()
                .id(taskId)
                .status("SUCCESS")
                .result(limit(result))
                .durationMs(durationMs)
                .errorMsg("")
                .updateTime(new Date())
                .build());
    }

    private void markFailed(String taskId, Exception error) {
        try {
            taskMapper.updateById(StudyTaskDO.builder()
                    .id(taskId)
                    .status("FAILED")
                    .errorMsg(StrUtil.sub(StrUtil.blankToDefault(error.getMessage(), error.getClass().getSimpleName()),
                            0, MAX_ERROR_CHARS))
                    .updateTime(new Date())
                    .build());
        } catch (Exception e) {
            log.error("标记任务失败状态时出错, taskId={}", taskId, e);
        }
    }
}
