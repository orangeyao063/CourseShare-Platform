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

import java.util.List;

/**
 * 学习画像：从薄弱点聚合表读取某用户在某门课上的 Top 薄弱知识点，供 AI 助教的人设注入。
 */
public interface LearningProfileService {

    /**
     * 单个薄弱点视图
     *
     * @param kp        知识点
     * @param mastery   掌握度，0~1，越低越薄弱
     * @param attempts  累计作答次数
     * @param corrects  累计答对次数
     * @param courseId  归属课程ID，可为空（全局）；前端据此把「针对练」限定在同一门课
     */
    record WeaknessView(String kp, double mastery, int attempts, int corrects, String courseId) {
    }

    /**
     * 取该用户在该课程上最薄弱的若干知识点（已按掌握度升序，只含真正薄弱且有一定样本的项）
     *
     * @param userId    用户（与长期记忆同一口径）
     * @param courseId  课程ID，空视为全局
     * @param limit     返回条数上限
     */
    List<WeaknessView> getTopWeakness(String userId, String courseId, int limit);

    /**
     * 跨全部课程聚合的 Top 薄弱知识点（「我的」页学习画像用）。
     * <p>
     * 同一知识点在多门课都出现过时，取掌握度最低的一条——最薄弱的那次最能说明问题。
     *
     * @param userId 用户
     * @param limit  返回条数上限
     */
    List<WeaknessView> getTopWeaknessAcrossCourses(String userId, int limit);
}
