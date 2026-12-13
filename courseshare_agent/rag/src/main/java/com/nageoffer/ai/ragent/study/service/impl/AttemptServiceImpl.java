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
import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nageoffer.ai.ragent.framework.exception.ServiceException;
import com.nageoffer.ai.ragent.study.support.ExerciseJson;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nageoffer.ai.ragent.study.dao.entity.ExerciseAttemptDO;
import com.nageoffer.ai.ragent.study.dao.entity.ExerciseDO;
import com.nageoffer.ai.ragent.study.dao.mapper.ExerciseAttemptMapper;
import com.nageoffer.ai.ragent.study.dao.mapper.ExerciseMapper;
import com.nageoffer.ai.ragent.study.dao.mapper.UserWeaknessMapper;
import com.nageoffer.ai.ragent.study.service.AttemptService;
import com.nageoffer.ai.ragent.study.service.ExerciseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.TreeMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AttemptServiceImpl implements AttemptService {

    /**
     * 无课程时的兜底键：空串是实值，能保证（用户, "", 知识点）唯一，避免 NULL≠NULL 造成重复行
     */
    private static final String GLOBAL_COURSE = "";

    private final ExerciseMapper exerciseMapper;
    private final ExerciseAttemptMapper attemptMapper;
    private final UserWeaknessMapper weaknessMapper;

    private final ExerciseService exerciseService;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public AttemptResult record(String userId, String setId, String submissionId, List<AttemptItem> items) {
        if (StrUtil.isBlank(userId) || StrUtil.isBlank(setId)
                || submissionId == null || !submissionId.matches("[A-Za-z0-9_-]{16,64}")
                || items == null || items.isEmpty() || items.size() > 100) {
            throw new ServiceException("请提交有效的题集、提交编号和作答");
        }
        String courseId = StrUtil.nullToDefault(exerciseService.getCourseId(setId), GLOBAL_COURSE);
        Map<String, List<Integer>> choices = new TreeMap<>();
        for (AttemptItem item : items) {
            if (item == null || StrUtil.isBlank(item.exerciseId())
                    || choices.putIfAbsent(item.exerciseId(), submittedIndexes(item)) != null) {
                throw new ServiceException("每道题只能在同一次提交中作答一次");
            }
        }
        String hash = DigestUtil.sha256Hex(JSONUtil.toJsonStr(List.of(setId, choices)));
        if (attemptMapper.reserveSubmission(userId, submissionId, hash) == 0) {
            String result = attemptMapper.findSubmissionResult(userId, submissionId, hash);
            if (result == null) {
                throw new ServiceException("该提交编号已用于其他作答");
            }
            try {
                return objectMapper.readValue(result, AttemptResult.class);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("无法读取已保存的作答结果", e);
            }
        }

        int correctCount = 0;
        List<AttemptFeedback> feedback = new ArrayList<>(choices.size());
        List<WeaknessUpdate> weaknessUpdates = new ArrayList<>();
        for (var entry : choices.entrySet()) {
            ExerciseDO exercise = exerciseMapper.selectById(entry.getKey());
            if (exercise == null || !setId.equals(exercise.getSetId()) || Integer.valueOf(1).equals(exercise.getDisabled())) {
                throw new ServiceException("题目不存在于当前可作答题集");
            }
            List<Integer> picked = entry.getValue();
            List<Integer> answers = answerIndexes(exercise);
            int optionCount = parseOptions(exercise.getOptions()).size();
            boolean multi = "multi".equals(ExerciseJson.normalizeType(exercise.getType()));
            if (answers.isEmpty() || answers.get(answers.size() - 1) >= optionCount) {
                throw new ServiceException("这道题缺少完整答案，请跳过该题或重新生成练习");
            }
            if ((!multi && picked.size() != 1) || picked.get(picked.size() - 1) >= optionCount) {
                throw new ServiceException("请选择有效选项");
            }
            boolean correct = picked.equals(answers);
            if (correct) {
                correctCount++;
            }
            String kp = StrUtil.trimToEmpty(exercise.getKp());
            Integer pickedIndex = multi ? null : picked.get(0);
            attemptMapper.insert(ExerciseAttemptDO.builder()
                    .userId(userId)
                    .courseId(courseId)
                    .setId(setId)
                    .exerciseId(exercise.getId())
                    .kp(kp.isEmpty() ? null : kp)
                    .pickedIndex(pickedIndex)
                    .pickedIndexes(multi ? JSONUtil.toJsonStr(picked) : null)
                    .correct(correct ? 1 : 0)
                    .submitTime(new Date())
                    .build());

            if (!kp.isEmpty() && attemptMapper.reserveMasteryCredit(userId, exercise.getId()) == 1) {
                weaknessUpdates.add(new WeaknessUpdate(courseId, kp, correct ? 1 : 0));
            }
            feedback.add(new AttemptFeedback(exercise.getId(), correct, pickedIndex,
                    multi ? null : exercise.getAnswerIndex(), picked, answers, exercise.getAnswer(),
                    exercise.getExplanation(), kp.isEmpty() ? "未标注" : kp));
        }
        weaknessUpdates.sort(Comparator.comparing(WeaknessUpdate::courseId).thenComparing(WeaknessUpdate::kp));
        for (WeaknessUpdate update : weaknessUpdates) {
            weaknessMapper.recordAnswer(userId, update.courseId(), update.kp(), update.correct());
        }
        AttemptResult result = new AttemptResult(choices.size(), correctCount, feedback);
        try {
            attemptMapper.completeSubmission(userId, submissionId, objectMapper.writeValueAsString(result));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法保存作答结果", e);
        }
        return result;
    }

    private static List<Integer> submittedIndexes(AttemptItem item) {
        List<Integer> indexes = item.pickedIndexes();
        if (item.pickedIndex() != null && indexes == null) {
            indexes = List.of(item.pickedIndex());
        }
        if (indexes == null || indexes.isEmpty() || indexes.size() > 26
                || indexes.stream().anyMatch(index -> index == null || index < 0)
                || indexes.stream().distinct().count() != indexes.size()
                || (item.pickedIndex() != null && item.pickedIndexes() != null)) {
            throw new ServiceException("请选择有效且不重复的选项");
        }
        return indexes.stream().sorted().toList();
    }

    private static List<Integer> answerIndexes(ExerciseDO exercise) {
        if ("multi".equals(ExerciseJson.normalizeType(exercise.getType()))) {
            List<Integer> indexes = ExerciseJson.parseIndexes(exercise.getAnswerIndexes());
            return indexes.size() < 2 ? List.of() : indexes;
        }
        Integer index = exercise.getAnswerIndex();
        return index == null || index < 0 ? List.of() : List.of(index);
    }

    @Override
    public List<AttemptDetail> listAttempts(String userId, String courseId, boolean wrongOnly, int limit) {
        String uid = StrUtil.blankToDefault(userId, "local");
        int size = (limit <= 0 || limit > 100) ? 50 : limit;
        LambdaQueryWrapper<ExerciseAttemptDO> query = new LambdaQueryWrapper<ExerciseAttemptDO>()
                .eq(ExerciseAttemptDO::getUserId, uid)
                .orderByDesc(ExerciseAttemptDO::getSubmitTime)
                .last("limit " + size);
        if (StrUtil.isNotBlank(courseId)) {
            query.eq(ExerciseAttemptDO::getCourseId, courseId);
        }
        if (wrongOnly) {
            query.eq(ExerciseAttemptDO::getCorrect, 0);
        }
        List<ExerciseAttemptDO> attempts = attemptMapper.selectList(query);
        if (attempts == null || attempts.isEmpty()) {
            return List.of();
        }

        List<String> exerciseIds = new ArrayList<>();
        for (ExerciseAttemptDO attempt : attempts) {
            if (StrUtil.isNotBlank(attempt.getExerciseId()) && !exerciseIds.contains(attempt.getExerciseId())) {
                exerciseIds.add(attempt.getExerciseId());
            }
        }
        if (exerciseIds.isEmpty()) {
            return List.of();
        }
        Map<String, ExerciseDO> exercises = new HashMap<>();
        for (ExerciseDO exercise : exerciseMapper.selectBatchIds(exerciseIds)) {
            exercises.put(exercise.getId(), exercise);
        }

        List<AttemptDetail> result = new ArrayList<>(attempts.size());
        Map<String, Boolean> visibleSets = new HashMap<>();
        for (ExerciseAttemptDO attempt : attempts) {
            ExerciseDO exercise = exercises.get(attempt.getExerciseId());
            // 历史记录也按当前题集权限判断，避免返回旧版本产生的越权作答。
            if (exercise == null || !visibleSets.computeIfAbsent(exercise.getSetId(), exerciseService::canAccessSet)) {
                continue;
            }
            result.add(new AttemptDetail(
                    attempt.getId(),
                    exercise.getId(),
                    exercise.getSetId(),
                    StrUtil.emptyIfNull(attempt.getCourseId()),
                    StrUtil.emptyToNull(StrUtil.blankToDefault(exercise.getKp(), attempt.getKp())),
                    exercise.getType(),
                    exercise.getStem(),
                    parseOptions(exercise.getOptions()),
                    attempt.getPickedIndex(),
                    "multi".equals(ExerciseJson.normalizeType(exercise.getType())) ? null : exercise.getAnswerIndex(),
                    ExerciseJson.parseIndexes(attempt.getPickedIndexes()),
                    answerIndexes(exercise),
                    exercise.getAnswer(),
                    exercise.getExplanation(),
                    attempt.getSubmitTime()));
        }
        return result;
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
            return List.of();
        }
    }

    private record WeaknessUpdate(String courseId, String kp, int correct) {
    }
}
