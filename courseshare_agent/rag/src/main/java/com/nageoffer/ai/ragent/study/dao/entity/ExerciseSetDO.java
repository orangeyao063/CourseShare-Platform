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
 * 练习套卷实体
 * <p>
 * 一次出题任务对应一份套卷，题目在 {@link ExerciseDO}。套卷保留出题参数与来源资料，
 * 是为了「同一份课件换个难度再出一套」时能对照，也为了导出时能带上出处。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_exercise_set")
public class ExerciseSetDO {

    @TableId(type = IdType.ASSIGN_ID)
    private String id;

    /**
     * 来源资料加工任务ID，便于从题库回溯到原始产出
     */
    private String taskId;

    private String kbId;

    /**
     * 归属课程ID，来自出题请求；薄弱点聚合按课程隔离靠它
     */
    private String courseId;

    /**
     * 套卷标题，默认取任务标题
     */
    private String title;

    /**
     * 套内题目数（不含已标记废题的）
     */
    private Integer questionCount;

    /**
     * 来源资料ID，JSON 数组文本
     */
    private String docIds;

    /**
     * 出题参数，JSON 文本（题型、难度、题量、额外要求）
     */
    private String options;

    private String model;

    private String createdBy;

    private Date createTime;

    private Date updateTime;

    @TableLogic
    private Integer deleted;
}
