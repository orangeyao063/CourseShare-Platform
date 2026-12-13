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

package com.nageoffer.ai.ragent.knowledge.dao.entity;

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
 * 课程与知识库的绑定
 * <p>
 * 一门课一个 collection：检索时只查这一个，天然隔离；用元数据过滤则依赖"每个查询都记得加条件"，
 * 漏一处就会串课。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_course_kb_binding")
public class CourseKbBindingDO {

    @TableId(type = IdType.ASSIGN_ID)
    private String id;

    /**
     * 业务系统的课程 ID
     */
    private String courseId;

    private String courseName;

    private String kbId;

    /**
     * 向量集合名，由 courseId 派生
     */
    private String collectionName;

    private Date createTime;

    private Date updateTime;

    @TableLogic
    private Integer deleted;
}
