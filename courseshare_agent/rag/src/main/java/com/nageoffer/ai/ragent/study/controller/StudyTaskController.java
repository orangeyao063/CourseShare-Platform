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

package com.nageoffer.ai.ragent.study.controller;

import com.nageoffer.ai.ragent.framework.convention.Result;
import com.nageoffer.ai.ragent.framework.web.Results;
import com.nageoffer.ai.ragent.study.controller.request.StudyTaskCreateRequest;
import com.nageoffer.ai.ragent.study.dao.entity.StudyTaskDO;
import com.nageoffer.ai.ragent.study.service.StudyTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 资料加工：多份资料 → 总结 / 生成资料 / 练习题
 * <p>
 * 执行是异步的（本地 8B 一次调用几十秒，整份资料要跑好几分钟），创建后立即返回任务ID，
 * 前端按 {@code doneSegments / totalSegments} 轮询进度。
 */
@RestController
@RequestMapping("/study")
@RequiredArgsConstructor
public class StudyTaskController {

    private final StudyTaskService studyTaskService;

    /**
     * 创建加工任务
     */
    @PostMapping("/tasks")
    public Result<String> create(@RequestBody StudyTaskCreateRequest request) {
        return Results.success(studyTaskService.create(request));
    }

    /**
     * 查询任务进度与产出
     */
    @GetMapping("/tasks/{id}")
    public Result<StudyTaskDO> query(@PathVariable("id") String id) {
        return Results.success(studyTaskService.queryById(id));
    }

    /**
     * 最近任务
     */
    @GetMapping("/tasks")
    public Result<List<StudyTaskDO>> list(@RequestParam(value = "limit", defaultValue = "20") int limit) {
        return Results.success(studyTaskService.listRecent(limit));
    }

    /**
     * 失败重跑
     */
    @PostMapping("/tasks/{id}/retry")
    public Result<Void> retry(@PathVariable("id") String id) {
        studyTaskService.retry(id);
        return Results.success();
    }
}
