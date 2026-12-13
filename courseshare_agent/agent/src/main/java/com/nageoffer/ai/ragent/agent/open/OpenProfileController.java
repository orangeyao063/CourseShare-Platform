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

package com.nageoffer.ai.ragent.agent.open;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.nageoffer.ai.ragent.agent.config.ConditionalOnAgentEngine;
import com.nageoffer.ai.ragent.agent.dao.entity.AgentMemoryDO;
import com.nageoffer.ai.ragent.agent.dao.mapper.AgentMemoryMapper;
import com.nageoffer.ai.ragent.framework.context.LoginUser;
import com.nageoffer.ai.ragent.framework.convention.Result;
import com.nageoffer.ai.ragent.framework.web.Results;
import com.nageoffer.ai.ragent.study.service.LearningProfileService;
import com.nageoffer.ai.ragent.user.service.ExternalUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「我的」页 AI 个性化卡片：长期记忆 + 学习足迹。
 *
 * <p>长期记忆由对话管线异步沉淀（t_agent_memory），此前对用户完全不可见；
 * 这里把它摊开给用户看，并支持单条忘记 / 一键清空——可看、可控是记忆功能能被接受的前提。
 * 用户身份沿用开放接口约定：X-External-User 传课享 openid，首次调用自动建内部账号。
 */
@Slf4j
@RestController
@RequestMapping("/open/v1")
@ConditionalOnAgentEngine
@RequiredArgsConstructor
public class OpenProfileController {

    /** 业务系统的终端用户标识（课享 openid） */
    private static final String HEADER_EXTERNAL_USER = "X-External-User";

    private final ExternalUserService externalUserService;
    private final AgentMemoryMapper agentMemoryMapper;
    private final JdbcTemplate jdbcTemplate;
    private final LearningProfileService learningProfileService;

    /**
     * 个性化概览：AI 记住的事（生效中的记忆条目）+ 学习足迹统计。
     */
    @GetMapping("/profile")
    public Result<Map<String, Object>> profile(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);

        // 记忆：与记忆仓库同一口径（未失效 invalid_at IS NULL），新的在前
        List<Map<String, Object>> memory = agentMemoryMapper.selectList(Wrappers.lambdaQuery(AgentMemoryDO.class)
                        .eq(AgentMemoryDO::getUserId, user.getUserId())
                        .isNull(AgentMemoryDO::getInvalidAt)
                        .orderByDesc(AgentMemoryDO::getCreateTime)
                        .orderByDesc(AgentMemoryDO::getId))
                .stream()
                .limit(20)
                .map(row -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", row.getId());
                    item.put("content", row.getContent());
                    item.put("createTime", row.getCreateTime());
                    return item;
                })
                .toList();

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("conversations", countOf("select count(*) from t_agent_conversation where user_id = ? and deleted = 0", user.getUserId()));
        stats.put("exerciseSets", countOf("select count(*) from t_exercise_set where created_by = ? and deleted = 0", user.getUsername()));
        stats.put("exerciseQuestions", countOf("select coalesce(sum(question_count), 0) from t_exercise_set where created_by = ? and deleted = 0", user.getUsername()));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("memory", memory);
        data.put("stats", stats);
        // 学习画像：答题回写沉淀出的薄弱知识点，让「AI 记住我的弱点」这件事可见
        data.put("weakness", learningProfileService.getTopWeaknessAcrossCourses(user.getUserId(), 5));
        return Results.success(data);
    }

    /**
     * 忘掉单条记忆：软失效（invalid_at 置为当前时间），保留审计痕迹，不物理删除。
     */
    @DeleteMapping("/profile/memory/{id}")
    public Result<Void> forget(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser,
                               @PathVariable String id) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        agentMemoryMapper.update(null, Wrappers.lambdaUpdate(AgentMemoryDO.class)
                .eq(AgentMemoryDO::getId, id)
                .eq(AgentMemoryDO::getUserId, user.getUserId())
                .isNull(AgentMemoryDO::getInvalidAt)
                .set(AgentMemoryDO::getInvalidAt, new Date()));
        return Results.success();
    }

    /**
     * 清空全部记忆（同样软失效，可审计）。
     */
    @DeleteMapping("/profile/memory")
    public Result<Void> forgetAll(@RequestHeader(HEADER_EXTERNAL_USER) String externalUser) {
        LoginUser user = externalUserService.ensureUser(externalUser, null);
        agentMemoryMapper.update(null, Wrappers.lambdaUpdate(AgentMemoryDO.class)
                .eq(AgentMemoryDO::getUserId, user.getUserId())
                .isNull(AgentMemoryDO::getInvalidAt)
                .set(AgentMemoryDO::getInvalidAt, new Date()));
        return Results.success();
    }

    private int countOf(String sql, String arg) {
        try {
            Integer value = jdbcTemplate.queryForObject(sql, Integer.class, arg);
            return value == null ? 0 : value;
        } catch (Exception e) {
            log.warn("个性化统计查询失败, sql={}, 原因={}", sql, e.getMessage());
            return 0;
        }
    }
}
