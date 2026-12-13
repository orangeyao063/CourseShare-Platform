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

package com.nageoffer.ai.ragent.study.controller.request;

import lombok.Data;

import java.util.List;

/**
 * 创建资料加工任务
 */
@Data
public class StudyTaskCreateRequest {

    /**
     * 参与的资料ID，至少一份，可跨知识库
     */
    private List<String> docIds;

    /**
     * summarize / rewrite / exercise
     */
    private String action;

    /**
     * 任务标题，留空取首份资料名
     */
    private String title;

    /**
     * 练习题数量，仅 exercise 生效
     */
    private Integer questionCount;

    /**
     * 题型：single 单选 / multiple 多选 / judge 判断 / short 简答，留空默认 single
     */
    private List<String> questionTypes;

    /**
     * 难度：easy / medium / hard，留空 medium
     */
    private String difficulty;

    /**
     * 额外要求，原样拼进提示词（如「重点覆盖第三章」「每题给解析」）
     */
    private String requirement;
}
