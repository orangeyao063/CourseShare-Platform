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

import com.nageoffer.ai.ragent.study.controller.request.StudyTaskCreateRequest;
import com.nageoffer.ai.ragent.study.dao.entity.StudyTaskDO;

import java.util.List;

/**
 * 资料加工：把多份已入库的资料交给模型做总结 / 重写 / 出题
 */
public interface StudyTaskService {

    /**
     * 创建任务并异步执行，立即返回任务ID
     */
    String create(StudyTaskCreateRequest request);

    /**
     * 查询任务（含结果与进度）
     */
    StudyTaskDO queryById(String id);

    /**
     * 最近任务列表
     */
    List<StudyTaskDO> listRecent(int limit);

    /**
     * 失败重跑
     */
    void retry(String id);
}
