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

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 用户薄弱点（按 用户 + 课程 + 知识点 聚合的掌握度）
 * <p>
 * 每次作答后增量更新：attempts / corrects 累加，mastery = corrects / attempts。
 * AI 助教的人设会注入这里的 Top 薄弱点，使辅导主动偏向学生没掌握的地方。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_user_weakness")
public class UserWeaknessDO {

    private String userId;

    private String courseId;

    /**
     * 知识点；空知识点统一归为「综合」
     */
    private String kp;

    /**
     * 累计作答次数
     */
    private Integer attempts;

    /**
     * 累计答对次数
     */
    private Integer corrects;

    /**
     * 掌握度，0~1，越低越薄弱
     */
    private Double mastery;

    private Date lastTime;
}
