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

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.framework.exception.ServiceException;
import com.nageoffer.ai.ragent.study.controller.vo.ExerciseSetDetailVO;
import com.nageoffer.ai.ragent.study.controller.vo.ExerciseSetVO;
import com.nageoffer.ai.ragent.study.controller.vo.ExerciseVO;
import com.nageoffer.ai.ragent.study.dao.entity.ExerciseDO;
import com.nageoffer.ai.ragent.study.dao.entity.ExerciseSetDO;
import com.nageoffer.ai.ragent.study.dao.entity.StudyTaskDO;
import com.nageoffer.ai.ragent.study.dao.mapper.ExerciseMapper;
import com.nageoffer.ai.ragent.study.dao.mapper.ExerciseSetMapper;
import com.nageoffer.ai.ragent.study.service.ExerciseService;
import com.nageoffer.ai.ragent.study.support.ExerciseJson;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 题库实现
 * <p>
 * 落库来源是 {@code StudyTaskServiceImpl#mergeExercises} 产出的规范化 JSON：
 * 那里已经剥掉选项前缀、把 answer 对齐成选项原文、丢掉对不齐的题，
 * 这里只做搬运与编号，不再校验答案——两层都改同一份数据，只会互相覆盖。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExerciseServiceImpl implements ExerciseService {

    /**
     * 判断题的固定选项，导出时不给字母编号
     */
    private static final String TYPE_JUDGE = "judge";

    private final ExerciseSetMapper setMapper;
    private final ExerciseMapper exerciseMapper;

    @Override
    public String saveFromTask(StudyTaskDO task, JSONArray exercises) {
        if (task == null) {
            return null;
        }
        return persist(task.getId(), task.getKbId(), task.getTitle(), task.getDocIds(),
                task.getOptions(), task.getModel(), exercises, task.getCreatedBy(), null);
    }

    @Override
    public String saveGenerated(String taskId, String kbId, String title, String docIds, String options,
                                String model, JSONArray exercises, String owner, String courseId) {
        return persist(taskId, kbId, title, docIds, options, model, exercises, owner, courseId);
    }

    @Override
    public String getCourseId(String setId) {
        return requireOwnedSet(setId).getCourseId();
    }

    private String persist(String taskId, String kbId, String title, String docIds, String options,
                           String model, JSONArray exercises, String owner, String courseId) {
        if (exercises == null || exercises.isEmpty()) {
            return null;
        }
        try {
            // 重试会整条重跑，同一任务只保留最新一套，否则列表里会堆一串重复套卷
            if (StrUtil.isNotBlank(taskId)) {
                removeByTaskId(taskId);
            }

            ExerciseSetDO set = ExerciseSetDO.builder()
                    .taskId(taskId)
                    .kbId(kbId)
                    .courseId(StrUtil.isBlank(courseId) ? null : courseId)
                    .title(title)
                    .docIds(docIds)
                    .options(options)
                    .model(model)
                    .createdBy(StrUtil.blankToDefault(StrUtil.blankToDefault(owner, UserContext.getUsername()), "local"))
                    .questionCount(0)
                    .createTime(new Date())
                    .updateTime(new Date())
                    .build();
            // ASSIGN_ID 在 insert 后回填主键，题目要靠它建立归属
            setMapper.insert(set);
            if (StrUtil.isBlank(set.getId())) {
                log.warn("题库落库失败: 套卷主键未回填, taskId={}", taskId);
                return null;
            }

            int seq = 0;
            for (Object element : exercises) {
                JSONObject raw = element instanceof JSONObject obj ? obj : JSONUtil.parseObj(element);
                ExerciseDO exercise = toExercise(set.getId(), ++seq, raw);
                if (exercise == null) {
                    seq--;
                    continue;
                }
                exerciseMapper.insert(exercise);
            }

            if (seq == 0) {
                // 一条都没插进去就别留空套卷，列表里挂着个 0 题的壳子更误导
                setMapper.deleteById(set.getId());
                log.warn("题库落库放弃: 无有效题目, taskId={}", taskId);
                return null;
            }

            setMapper.updateById(ExerciseSetDO.builder()
                    .id(set.getId())
                    .questionCount(seq)
                    .updateTime(new Date())
                    .build());
            log.info("题库落库完成, setId={}, taskId={}, 题目数={}", set.getId(), taskId, seq);
            return set.getId();
        } catch (Exception e) {
            // 题目已经生成成功，写库失败不能反过来把任务标成失败
            log.error("题库落库异常, taskId={}", taskId, e);
            return null;
        }
    }

    /**
     * 单条题目转换；缺题干或答案的题丢弃（与出题侧同一条底线：宁可少一题，不留半道题）
     */
    private ExerciseDO toExercise(String setId, int seq, JSONObject raw) {
        String stem = StrUtil.trimToEmpty(raw.getStr("stem"));
        String answer = StrUtil.trimToEmpty(raw.getStr("answer"));
        JSONArray optionArray = raw.getJSONArray("options");
        if (StrUtil.isBlank(stem) || StrUtil.isBlank(answer)) {
            return null;
        }
        List<String> options = new ArrayList<>();
        if (optionArray != null) {
            for (Object option : optionArray) {
                options.add(StrUtil.nullToEmpty(String.valueOf(option)));
            }
        }
        String type = normalizeType(raw.getStr("type"));
        JSONArray rawIndexes = raw.getJSONArray("answerIndexes");
        List<Integer> answerIndexes = ExerciseJson.parseIndexes(rawIndexes == null ? null : rawIndexes.toString());
        if ("multi".equals(type) && (answerIndexes.size() < 2 || answerIndexes.get(answerIndexes.size() - 1) >= options.size())) {
            return null;
        }
        Integer answerIndex = "multi".equals(type) ? null : raw.getInt("answerIndex");
        if (!"multi".equals(type) && (answerIndex == null || answerIndex < 0 || answerIndex >= options.size())) {
            // 出题侧写过 answerIndex，缺了说明是补齐的历史数据，按原文现算一次
            answerIndex = options.indexOf(answer);
            if (answerIndex < 0) {
                answerIndex = null;
            }
        }
        return ExerciseDO.builder()
                .setId(setId)
                .seq(seq)
                .type(type)
                .stem(stem)
                .options(JSONUtil.toJsonStr(options))
                .answer(answer)
                .answerIndex(answerIndex)
                .answerIndexes("multi".equals(type) ? JSONUtil.toJsonStr(answerIndexes) : null)
                .explanation(StrUtil.emptyIfNull(raw.getStr("explanation")))
                .kp(normalizeKp(raw.getStr("kp")))
                .difficulty(StrUtil.emptyIfNull(raw.getStr("difficulty")))
                .disabled(0)
                .createTime(new Date())
                .updateTime(new Date())
                .build();
    }

    private static final Set<String> GENERIC_KP = Set.of("综合", "概述", "总结", "分析", "本质", "跨学科", "其他");

    /**
     * 知识点归一化：去空白、截断、过滤泛词。空值返回 null，不落库。
     * 「综合」这类词会把薄弱点画像变成假学科，必须在入库前拦住。
     */
    private String normalizeKp(String raw) {
        String kp = StrUtil.trimToEmpty(raw);
        if (kp.isEmpty() || GENERIC_KP.contains(kp)) {
            return null;
        }
        return kp.length() > 24 ? kp.substring(0, 24) : kp;
    }

    @Override
    public List<ExerciseSetVO> listSets(int limit) {
        int size = limit <= 0 || limit > 100 ? 20 : limit;
        LambdaQueryWrapper<ExerciseSetDO> wrapper = new LambdaQueryWrapper<ExerciseSetDO>()
                .orderByDesc(ExerciseSetDO::getCreateTime)
                .last("limit " + size);
        if (!UserContext.isAdmin()) {
            // 普通用户只看自己的；"local" 是改造前的历史数据，保持可见否则用户会突然找不到以前生成的题
            String me = StrUtil.blankToDefault(UserContext.getUsername(), "local");
            wrapper.and(w -> w.eq(ExerciseSetDO::getCreatedBy, me)
                    .or().eq(ExerciseSetDO::getCreatedBy, "local")
                    .or().isNull(ExerciseSetDO::getCreatedBy));
        }
        List<ExerciseSetDO> sets = setMapper.selectList(wrapper);
        if (sets == null || sets.isEmpty()) {
            return List.of();
        }
        List<ExerciseSetVO> result = new ArrayList<>(sets.size());
        for (ExerciseSetDO set : sets) {
            List<ExerciseDO> exercises = loadExercises(set.getId());
            result.add(ExerciseSetVO.builder()
                    .id(set.getId())
                    .title(set.getTitle())
                    .questionCount(set.getQuestionCount())
                    .typeSummary(summarizeTypes(exercises))
                    .model(set.getModel())
                    .createTime(set.getCreateTime())
                    .build());
        }
        return result;
    }

    @Override
    public ExerciseSetDetailVO detail(String setId) {
        ExerciseSetDO set = requireOwnedSet(setId);
        List<ExerciseVO> exercises = new ArrayList<>();
        for (ExerciseDO exercise : loadExercises(setId)) {
            exercises.add(toVO(exercise));
        }
        return ExerciseSetDetailVO.builder()
                .id(set.getId())
                .title(set.getTitle())
                .questionCount(set.getQuestionCount())
                .options(set.getOptions())
                .model(set.getModel())
                .createTime(set.getCreateTime())
                .exercises(exercises)
                .build();
    }

    @Override
    public ExportFile exportMarkdown(String setId) {
        ExerciseSetDO set = requireOwnedSet(setId);
        String title = StrUtil.blankToDefault(set.getTitle(), "练习题");
        String filename = safeFilename(title) + "-" + DateUtil.format(new Date(), "yyyyMMdd") + ".md";
        return new ExportFile(filename, renderMarkdown(setId));
    }

    @Override
    public String renderMarkdown(String setId) {
        ExerciseSetDO set = setMapper.selectById(setId);
        if (set == null) {
            throw new ServiceException("套卷不存在");
        }
        List<ExerciseDO> all = loadExercises(setId);
        // 废题只影响导出与统计，详情接口仍然返回，用户才能撤销
        List<ExerciseDO> valid = all.stream()
                .filter(exercise -> !Integer.valueOf(1).equals(exercise.getDisabled()))
                .toList();
        if (valid.isEmpty()) {
            throw new ServiceException("这套题没有可导出的题目");
        }

        Map<String, List<ExerciseDO>> grouped = new LinkedHashMap<>();
        for (ExerciseDO exercise : valid) {
            grouped.computeIfAbsent(normalizeType(exercise.getType()), key -> new ArrayList<>()).add(exercise);
        }

        StringBuilder md = new StringBuilder(1024);
        md.append("# ").append(StrUtil.blankToDefault(set.getTitle(), "练习题")).append("\n\n");
        md.append("> 共 ").append(valid.size()).append(" 题");
        if (set.getCreateTime() != null) {
            md.append(" ｜ 生成于 ").append(DateUtil.formatDateTime(set.getCreateTime()));
        }
        md.append("\n>\n> ").append(sourceNote(set.getOptions())).append("\n\n");

        // 正文按题型分组，编号全局连续：分组后还沿用库里的 seq 会出现 1、3、7 这种跳号
        List<ExerciseDO> ordered = new ArrayList<>(valid.size());
        String[] headings = {"一", "二", "三", "四", "五", "六"};
        int section = 0;
        for (Map.Entry<String, List<ExerciseDO>> entry : grouped.entrySet()) {
            String heading = section < headings.length ? headings[section] : String.valueOf(section + 1);
            md.append("## ").append(heading).append("、").append(typeName(entry.getKey()))
                    .append("（").append(entry.getValue().size()).append(" 题）\n\n");
            for (ExerciseDO exercise : entry.getValue()) {
                ordered.add(exercise);
                md.append("**").append(ordered.size()).append(".** ")
                        .append(exercise.getStem()).append("\n\n");
                List<String> options = parseOptions(exercise.getOptions());
                for (int i = 0; i < options.size(); i++) {
                    if (TYPE_JUDGE.equals(normalizeType(exercise.getType()))) {
                        // 判断题的「对/错」本身就是答案形态，加 A/B 反而绕
                        md.append(options.get(i)).append("\n");
                    } else {
                        md.append((char) ('A' + i)).append(". ").append(options.get(i)).append("\n");
                    }
                }
                md.append("\n");
            }
            section++;
        }

        md.append("---\n\n## 参考答案与解析\n\n");
        for (int i = 0; i < ordered.size(); i++) {
            ExerciseDO exercise = ordered.get(i);
            md.append("**").append(i + 1).append(".** ")
                    .append(answerText(exercise)).append("\n\n");
            if (StrUtil.isNotBlank(exercise.getExplanation())) {
                md.append("> 解析：").append(exercise.getExplanation()).append("\n\n");
            }
        }

        return md.toString();
    }

    @Override
    public void markDisabled(String exerciseId, boolean disabled) {
        ExerciseDO exercise = exerciseMapper.selectById(exerciseId);
        if (exercise == null) {
            throw new ServiceException("题目不存在");
        }
        requireOwnedSet(exercise.getSetId());
        exerciseMapper.update(null, new LambdaUpdateWrapper<ExerciseDO>()
                .eq(ExerciseDO::getId, exerciseId)
                .set(ExerciseDO::getDisabled, disabled ? 1 : 0)
                .set(ExerciseDO::getUpdateTime, new Date()));
        refreshCount(exercise.getSetId());
    }

    @Override
    public void deleteExercise(String exerciseId) {
        ExerciseDO exercise = exerciseMapper.selectById(exerciseId);
        if (exercise == null) {
            return;
        }
        requireOwnedSet(exercise.getSetId());
        exerciseMapper.deleteById(exerciseId);
        refreshCount(exercise.getSetId());
    }

    @Override
    public void deleteSet(String setId) {
        requireOwnedSet(setId);
        exerciseMapper.delete(new LambdaQueryWrapper<ExerciseDO>().eq(ExerciseDO::getSetId, setId));
        setMapper.deleteById(setId);
    }

    /**
     * 取套卷并校验归属：管理员放行，普通用户只能碰自己的（"local" 历史数据视为公共）
     * <p>
     * 读接口也校验，不只是写接口——题目和解析本身就是内容资产，能读就等于能拿走
     */
    private ExerciseSetDO requireOwnedSet(String setId) {
        ExerciseSetDO set = setMapper.selectById(setId);
        if (set == null) {
            throw new ServiceException("套卷不存在");
        }
        if (!canAccess(set)) {
            throw new ServiceException("无权访问该套卷");
        }
        return set;
    }

    @Override
    public boolean canAccessSet(String setId) {
        ExerciseSetDO set = setMapper.selectById(setId);
        return set != null && canAccess(set);
    }

    private boolean canAccess(ExerciseSetDO set) {
        String owner = StrUtil.emptyIfNull(set.getCreatedBy());
        return UserContext.isAdmin() || owner.isEmpty() || "local".equalsIgnoreCase(owner)
                || owner.equals(UserContext.getUsername());
    }

    /**
     * 清掉同一任务此前落过的套卷（重试场景）
     */
    private void removeByTaskId(String taskId) {
        List<ExerciseSetDO> olds = setMapper.selectList(new LambdaQueryWrapper<ExerciseSetDO>()
                .eq(ExerciseSetDO::getTaskId, taskId));
        if (olds == null || olds.isEmpty()) {
            return;
        }
        for (ExerciseSetDO old : olds) {
            deleteSet(old.getId());
        }
    }

    /**
     * 题目数只统计可用的，废题不该出现在「共 N 题」里
     */
    private void refreshCount(String setId) {        Long count = exerciseMapper.selectCount(new LambdaQueryWrapper<ExerciseDO>()
                .eq(ExerciseDO::getSetId, setId)
                .eq(ExerciseDO::getDisabled, 0));
        setMapper.updateById(ExerciseSetDO.builder()
                .id(setId)
                .questionCount(count == null ? 0 : count.intValue())
                .updateTime(new Date())
                .build());
    }

    private List<ExerciseDO> loadExercises(String setId) {
        List<ExerciseDO> exercises = exerciseMapper.selectList(new LambdaQueryWrapper<ExerciseDO>()
                .eq(ExerciseDO::getSetId, setId)
                .orderByAsc(ExerciseDO::getSeq));
        return exercises == null ? List.of() : exercises;
    }

    private ExerciseVO toVO(ExerciseDO exercise) {
        return ExerciseVO.builder()
                .id(exercise.getId())
                .seq(exercise.getSeq())
                .type(normalizeType(exercise.getType()))
                .typeName(typeName(exercise.getType()))
                .stem(exercise.getStem())
                .options(parseOptions(exercise.getOptions()))
                .answer(exercise.getAnswer())
                .answerIndex(exercise.getAnswerIndex())
                .answerIndexes(ExerciseJson.parseIndexes(exercise.getAnswerIndexes()))
                .explanation(exercise.getExplanation())
                .difficulty(exercise.getDifficulty())
                .disabled(Integer.valueOf(1).equals(exercise.getDisabled()))
                .build();
    }

    private List<String> parseOptions(String optionsJson) {
        if (StrUtil.isBlank(optionsJson)) {
            return List.of();
        }
        try {
            JSONArray array = JSONUtil.parseArray(optionsJson);
            List<String> options = new ArrayList<>(array.size());
            for (Object option : array) {
                options.add(StrUtil.nullToEmpty(String.valueOf(option)));
            }
            return options;
        } catch (Exception e) {
            log.warn("选项解析失败，按无选项处理: {}", optionsJson);
            return List.of();
        }
    }

    /**
     * 导出件必须自己说明来源：无资料生成的那批题，跟课件重点可能对不上
     */
    private String sourceNote(String optionsJson) {
        if (StrUtil.isBlank(optionsJson)) {
            return "由 Ragent 资料加工生成，建议人工复核后再使用。";
        }
        try {
            String source = JSONUtil.parseObj(optionsJson).getStr("source");
            if ("model_knowledge".equals(source)) {
                return "注意：本套题未使用课程资料，由模型通用知识生成，请核对准确性后再使用。";
            }
            if ("knowledge_base".equals(source)) {
                return "题目依据课程资料生成，建议人工复核后再使用。";
            }
        } catch (Exception ignored) {
            // 老数据不是 JSON，按默认文案走
        }
        return "由 Ragent 资料加工生成，题目源自所上传资料，建议人工复核后再使用。";
    }

    private String summarizeTypes(List<ExerciseDO> exercises) {
        Map<String, Integer> counter = new LinkedHashMap<>();
        for (ExerciseDO exercise : exercises) {
            if (Integer.valueOf(1).equals(exercise.getDisabled())) {
                continue;
            }
            counter.merge(normalizeType(exercise.getType()), 1, Integer::sum);
        }
        if (counter.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>(counter.size());
        counter.forEach((type, count) -> parts.add(typeName(type).replace("题", "") + " " + count));
        return String.join(" / ", parts);
    }

    /**
     * 模型给的多选类型有两种写法，统一成 multi
     */
    private String normalizeType(String type) {
        return ExerciseJson.normalizeType(type);
    }

    private String typeName(String type) {
        return switch (normalizeType(type)) {
            case "single" -> "单选题";
            case "multi" -> "多选题";
            case TYPE_JUDGE -> "判断题";
            default -> "其他题型";
        };
    }

    /**
     * 答案展示：判断题直接给「对/错」，其余给「B. 选项原文」；下标缺失时退回原文
     */
    private String answerText(ExerciseDO exercise) {
        String answer = StrUtil.nullToEmpty(exercise.getAnswer());
        if (TYPE_JUDGE.equals(normalizeType(exercise.getType()))) {
            return answer;
        }
        if ("multi".equals(normalizeType(exercise.getType()))) {
            List<Integer> indexes = ExerciseJson.parseIndexes(exercise.getAnswerIndexes());
            if (indexes.size() < 2) {
                return "历史题目缺少完整参考答案";
            }
            return indexes.stream().map(index -> String.valueOf((char) ('A' + index)))
                    .collect(java.util.stream.Collectors.joining("、")) + "  " + answer;
        }
        Integer index = exercise.getAnswerIndex();
        if (index == null || index < 0) {
            return answer;
        }
        return (char) ('A' + index) + ". " + answer;
    }

    private String safeFilename(String title) {
        String cleaned = title.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
        return StrUtil.isBlank(cleaned) ? "练习题" : StrUtil.sub(cleaned, 0, 40);
    }
}
