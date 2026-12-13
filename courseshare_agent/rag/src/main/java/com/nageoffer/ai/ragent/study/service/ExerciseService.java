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

import cn.hutool.json.JSONArray;
import com.nageoffer.ai.ragent.study.controller.vo.ExerciseSetDetailVO;
import com.nageoffer.ai.ragent.study.controller.vo.ExerciseSetVO;
import com.nageoffer.ai.ragent.study.dao.entity.StudyTaskDO;

import java.util.List;

/**
 * 题库：把出题任务的产出结构化，并提供查询、废题标记与导出
 * <p>
 * 落库失败不影响任务本身：题目已经从模型拿到了，写库出问题只记日志，
 * 不能让一个数据库异常把「已经成功的出题」标成失败。
 */
public interface ExerciseService {

    /**
     * 把一次出题任务的产出落库
     *
     * @param task      出题任务，用它的标题、知识库、来源资料、参数、模型
     * @param exercises 已规范化的题目数组（answer 已对齐选项原文）
     * @return 套卷ID；无有效题目或落库失败返回 null
     */
    String saveFromTask(StudyTaskDO task, JSONArray exercises);

    /**
     * 对话内出题的落库入口：没有加工任务，直接给套卷信息
     *
     * @param taskId   关联的任务ID，可为 null（对话内出题不属于任何批量任务）
     * @param owner    归属用户；异步线程上未必有请求上下文，由调用方显式传入
     * @param courseId 归属课程ID，用于把套卷与薄弱点按课程隔离；可为空
     */
    String saveGenerated(String taskId, String kbId, String title, String docIds, String options,
                         String model, JSONArray exercises, String owner, String courseId);

    /**
     * 取套卷归属的课程ID，作答回写时若前端没带 courseId 可据此兜底
     */
    String getCourseId(String setId);

    boolean canAccessSet(String setId);

    /**
     * 最近的套卷
     */
    List<ExerciseSetVO> listSets(int limit);

    /**
     * 套卷详情（含全部题目，已标记废题的也返回，由前端置灰而不是隐藏——用户需要能撤销）
     */
    ExerciseSetDetailVO detail(String setId);

    /**
     * 导出 Markdown：题目页 + 答案页
     */
    ExportFile exportMarkdown(String setId);

    /**
     * 只渲染不做归属校验，供「刚生成完立刻产出文档」的内部流程使用
     * <p>
     * 出题工具跑在异步线程上，那里没有请求级用户上下文，走 {@link #exportMarkdown} 会因为
     * 拿不到当前用户而误判无权；套卷是本次调用刚建的，不存在越权问题。
     */
    String renderMarkdown(String setId);

    /**
     * 标记 / 取消废题
     */
    void markDisabled(String exerciseId, boolean disabled);

    /**
     * 删除单题
     */
    void deleteExercise(String exerciseId);

    /**
     * 删除套卷（连带题目）
     */
    void deleteSet(String setId);

    /**
     * 导出结果：文件名 + 内容
     */
    record ExportFile(String filename, String content) {
    }
}
