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
 * 题目实体
 * <p>
 * {@code answer} 存选项原文而不是 A/B 字母，{@code answerIndex} 存下标用于程序判分：
 * 模型给的答案极不稳定（同一批里既有「A」也有「B选项」），入库前已在
 * {@code StudyTaskServiceImpl#normalizeExercise} 对齐过一次，两者必然一致。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_exercise")
public class ExerciseDO {

    @TableId(type = IdType.ASSIGN_ID)
    private String id;

    private String setId;

    /**
     * 套内序号，从 1 起
     */
    private Integer seq;

    /**
     * single / multi / judge
     */
    private String type;

    private String stem;

    /**
     * 选项，JSON 数组文本
     */
    private String options;

    /**
     * 正确答案的选项原文
     */
    private String answer;

    /**
     * 正确答案在 options 中的下标，从 0 起
     */
    private Integer answerIndex;

    private String answerIndexes;

    private String explanation;

    /**
     * 知识点，出题时由模型标注；用于按知识点聚合薄弱点。空则归入「综合」
     */
    private String kp;

    private String difficulty;

    /**
     * 1=已标记为废题，导出与统计时排除
     */
    private Integer disabled;

    private Date createTime;

    private Date updateTime;

    @TableLogic
    private Integer deleted;
}
