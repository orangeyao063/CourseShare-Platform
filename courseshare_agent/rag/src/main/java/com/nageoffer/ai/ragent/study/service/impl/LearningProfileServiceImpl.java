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
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.nageoffer.ai.ragent.study.dao.entity.UserWeaknessDO;
import com.nageoffer.ai.ragent.study.dao.mapper.UserWeaknessMapper;
import com.nageoffer.ai.ragent.study.service.LearningProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 学习画像实现
 * <p>
 * 只回「真正薄弱」的点：掌握度低于阈值（默认 0.8）且至少作答过一次，
 * 否则刚答错一道就列入薄弱点会太敏感，反而干扰辅导重点。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LearningProfileServiceImpl implements LearningProfileService {

    /**
     * 掌握度低于此值才视为薄弱
     */
    private static final double WEAK_THRESHOLD = 0.8;

    private final UserWeaknessMapper weaknessMapper;

    @Override
    public List<WeaknessView> getTopWeakness(String userId, String courseId, int limit) {
        String uid = StrUtil.blankToDefault(userId, "local");
        String cid = StrUtil.emptyIfNull(courseId);
        int n = (limit <= 0 || limit > 20) ? 5 : limit;
        List<UserWeaknessDO> rows = weaknessMapper.selectList(new LambdaQueryWrapper<UserWeaknessDO>()
                .eq(UserWeaknessDO::getUserId, uid)
                .eq(UserWeaknessDO::getCourseId, cid)
                .orderByAsc(UserWeaknessDO::getMastery)
                .orderByDesc(UserWeaknessDO::getAttempts)
                .last("limit " + n));
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<WeaknessView> result = new ArrayList<>(rows.size());
        for (UserWeaknessDO row : rows) {
            if (row.getAttempts() < 1 || row.getMastery() >= WEAK_THRESHOLD) {
                continue;
            }
            // 「综合」是历史上没标注知识点时的兜底桶，不是真知识点，不进画像
            String kp = StrUtil.trimToEmpty(row.getKp());
            if (kp.isEmpty() || "综合".equals(kp)) {
                continue;
            }
            result.add(new WeaknessView(kp, row.getMastery(), row.getAttempts(), row.getCorrects(),
                    row.getCourseId()));
        }
        return result;
    }

    @Override
    public List<WeaknessView> getTopWeaknessAcrossCourses(String userId, int limit) {
        String uid = StrUtil.blankToDefault(userId, "local");
        int n = (limit <= 0 || limit > 20) ? 5 : limit;
        // 多取一些再按知识点去重：同一知识点可能分布在多门课里
        List<UserWeaknessDO> rows = weaknessMapper.selectList(new LambdaQueryWrapper<UserWeaknessDO>()
                .eq(UserWeaknessDO::getUserId, uid)
                .orderByAsc(UserWeaknessDO::getMastery)
                .orderByDesc(UserWeaknessDO::getAttempts)
                .last("limit " + Math.max(n * 4, 20)));
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<String, WeaknessView> dedup = new LinkedHashMap<>();
        for (UserWeaknessDO row : rows) {
            if (row.getAttempts() < 1 || row.getMastery() >= WEAK_THRESHOLD) {
                continue;
            }
            String kp = StrUtil.trimToEmpty(row.getKp());
            // 「综合」是历史兜底桶；空知识点也不该长成画像里的一项
            if (kp.isEmpty() || "综合".equals(kp)) {
                continue;
            }
            // 已按掌握度升序，首次出现即该知识点最薄弱的一次
            dedup.putIfAbsent(kp, new WeaknessView(kp, row.getMastery(), row.getAttempts(), row.getCorrects(),
                    row.getCourseId()));
            if (dedup.size() >= n) {
                break;
            }
        }
        return new ArrayList<>(dedup.values());
    }
}
