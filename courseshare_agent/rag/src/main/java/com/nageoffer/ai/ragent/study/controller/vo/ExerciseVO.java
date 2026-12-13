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

package com.nageoffer.ai.ragent.study.controller.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 题目视图
 */
@Data
@Builder
public class ExerciseVO {

    private String id;

    private Integer seq;

    /**
     * single / multi / judge
     */
    private String type;

    /**
     * 题型中文名，前端直接展示
     */
    private String typeName;

    private String stem;

    private List<String> options;

    private String answer;

    private Integer answerIndex;

    private List<Integer> answerIndexes;

    private String explanation;

    private String difficulty;

    /**
     * 是否已标记为废题
     */
    private Boolean disabled;
}
