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

package com.nageoffer.ai.ragent.study.service;

import java.util.Date;
import java.util.List;

/**
 * 作答回写：把一次答题（可能多题）落库、重判分、并增量更新薄弱点掌握度。
 * <p>
 * 后端按库里的选项下标判分。
 * 薄弱点聚合的最小粒度是「用户 + 课程 + 知识点」，AI 助教的人设据此注入。
 */
public interface AttemptService {

    record AttemptItem(String exerciseId, Integer pickedIndex, List<Integer> pickedIndexes) {
    }

    /**
     * 单题反馈：判分结果 + 正确答案 + 解析，供前端判分后回显
     */
    record AttemptFeedback(String exerciseId, boolean correct, Integer pickedIndex,
                           Integer answerIndex, List<Integer> pickedIndexes, List<Integer> answerIndexes,
                           String answer, String explanation, String kp) {
    }

    /**
     * 一次提交的整体结果
     */
    record AttemptResult(int total, int correctCount, List<AttemptFeedback> feedback) {
    }

    /**
     * 作答明细（错题本用）：题目原文 + 用户所选 + 正确答案与解析
     */
    record AttemptDetail(String id, String exerciseId, String setId, String courseId, String kp, String type,
                         String stem, List<String> options, Integer pickedIndex, Integer answerIndex,
                         List<Integer> pickedIndexes, List<Integer> answerIndexes,
                         String answer, String explanation, Date submitTime) {
    }

    AttemptResult record(String userId, String setId, String submissionId, List<AttemptItem> items);

    /**
     * 最近的作答记录，供错题本查看。
     *
     * @param userId    用户
     * @param courseId  课程ID，空则不限课程
     * @param wrongOnly 只看答错的
     * @param limit     返回条数上限
     */
    List<AttemptDetail> listAttempts(String userId, String courseId, boolean wrongOnly, int limit);
}
