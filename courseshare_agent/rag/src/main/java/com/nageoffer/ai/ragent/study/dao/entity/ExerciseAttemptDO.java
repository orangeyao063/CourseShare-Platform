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
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 作答记录（一次答题流水）
 * <p>
 * 前端只传「选了哪个下标」，判分在后端重算：题目答案以库里的 {@code answerIndex} 为准，
 * 前端不可信（学生端改个请求就能把错的判成对）。薄弱点聚合的数据源就是这张表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_exercise_attempt")
public class ExerciseAttemptDO {

    @TableId(type = IdType.ASSIGN_ID)
    private String id;

    /**
     * 作答用户（外部账号名，与长期记忆同一口径）
     */
    private String userId;

    /**
     * 课程ID；可为空（例如通用知识出的题不属任何课），空时按用户全局聚合
     */
    private String courseId;

    private String setId;

    private String exerciseId;

    /**
     * 知识点，冗余自题目，便于不 join 直接聚合
     */
    private String kp;

    /**
     * 用户所选选项下标；多选题暂以主正确项下标参与判分（详见 AttemptService）
     */
    private Integer pickedIndex;

    private String pickedIndexes;

    /**
     * 后端重算结果：0=错，1=对
     */
    private Integer correct;

    private Date submitTime;
}
