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

package com.nageoffer.ai.ragent.study.service;

import java.util.List;

/**
 * 对话内出题：一次调用完成「检索 → 出题 → 落库 → 生成文档」
 * <p>
 * 与批量加工的区别：批量加工是「整份资料切段、逐段提炼、再归并」，适合几十页的课件，
 * 但要跑几分钟、只能异步排队；对话里用户等不了那么久，所以这里只做一次检索 + 一次生成，
 * 覆盖「就着这一章出十道题」的场景。两者共用同一套题目规范化（{@code ExerciseJson}）。
 */
public interface ExerciseGenerationService {

    /**
     * 出题并落库
     *
     * @param request 出题要求
     * @return 套卷与文档信息
     */
    GeneratedExercise generate(GenerateRequest request);

    /**
     * 出题要求
     *
     * @param topic      出题范围，同时用于知识库检索
     * @param count      题量
     * @param types      题型，single / multi / judge
     * @param difficulty 难度描述，可为空
     * @param owner      归属用户；工具跑在异步线程上，用户上下文未必传得过来，由调用方显式带上
     * @param courseId   归属课程ID，用于把套卷与薄弱点按课程隔离；可为空
     */
    record GenerateRequest(String topic, int count, List<String> types, String difficulty, String owner, String courseId) {
    }

    /**
     * 出题结果
     *
     * @param setId       套卷ID，前端据此下载与跳转题库
     * @param title       套卷标题
     * @param filename    文档文件名
     * @param markdown    完整文档内容（题目页 + 答案页）
     * @param sizeBytes   文档大小
     * @param questionNum 实际产出的题目数（可能少于请求题量）
     * @param grounded    是否基于课程资料；false 表示知识库没命中、由模型通用知识生成
     */
    record GeneratedExercise(String setId, String title, String filename, String markdown,
                             long sizeBytes, int questionNum, boolean grounded) {
    }
}
