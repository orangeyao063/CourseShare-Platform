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

package com.nageoffer.ai.ragent.study.dao.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 资料加工任务实体
 * <p>
 * 一次任务 = 若干份资料 + 一个动作（总结 / 生成资料 / 练习题），产出落 {@code result}。
 * 用一张表承载三类动作：动作差异只体现在提示词与产出格式上，状态机与进度完全一致。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_study_task")
public class StudyTaskDO {

    @TableId(type = IdType.ASSIGN_ID)
    private String id;

    /**
     * 资料所属知识库，允许为空（跨库选资料时留空）
     */
    private String kbId;

    /**
     * 任务标题，默认取首份资料名
     */
    private String title;

    /**
     * 动作：summarize / rewrite / exercise
     */
    private String action;

    /**
     * 参与的资料ID，JSON 数组文本
     */
    private String docIds;

    /**
     * 动作参数，JSON 文本（题目数量、题型、难度、额外要求）
     */
    private String options;

    /**
     * PENDING / RUNNING / SUCCESS / FAILED
     */
    private String status;

    /**
     * 分段总数：整份资料装不进 8K 上下文，必须按字符预算切段后逐段提炼
     */
    private Integer totalSegments;

    /**
     * 已完成分段数
     */
    private Integer doneSegments;

    /**
     * 最终产出
     */
    private String result;

    private String errorMsg;

    private String model;

    private Long durationMs;

    private String createdBy;

    private Date createTime;

    private Date updateTime;

    @TableLogic
    private Integer deleted;
}
