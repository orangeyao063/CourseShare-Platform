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
import com.nageoffer.ai.ragent.study.controller.vo.ExerciseSetDetailVO;
import com.nageoffer.ai.ragent.study.controller.vo.ExerciseSetVO;
import com.nageoffer.ai.ragent.study.service.ExerciseService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 题库：出题产出的结构化结果
 * <p>
 * 资料加工（{@code /study/tasks}）负责生成，这里负责使用：查套卷、改题目、导出成能发出去的文档。
 */
@RestController
@RequestMapping("/study")
@RequiredArgsConstructor
public class ExerciseController {

    private final ExerciseService exerciseService;

    /**
     * 最近套卷
     */
    @GetMapping("/sets")
    public Result<List<ExerciseSetVO>> listSets(@RequestParam(value = "limit", defaultValue = "20") int limit) {
        return Results.success(exerciseService.listSets(limit));
    }

    /**
     * 套卷详情（含题目，已标记废题的也会返回，前端置灰以便撤销）
     */
    @GetMapping("/sets/{setId}")
    public Result<ExerciseSetDetailVO> detail(@PathVariable("setId") String setId) {
        return Results.success(exerciseService.detail(setId));
    }

    /**
     * 导出 Markdown：题目页 + 答案页，直接下载
     */
    @GetMapping("/sets/{setId}/export")
    public void export(@PathVariable("setId") String setId, HttpServletResponse response) throws IOException {
        ExerciseService.ExportFile file = exerciseService.exportMarkdown(setId);
        response.setContentType("text/markdown;charset=UTF-8");
        response.setHeader("Content-Disposition", ContentDisposition.attachment()
                .filename(file.filename(), StandardCharsets.UTF_8)
                .build()
                .toString());
        response.getOutputStream().write(file.content().getBytes(StandardCharsets.UTF_8));
        response.flushBuffer();
    }

    /**
     * 标记 / 取消废题
     */
    @PostMapping("/exercises/{exerciseId}/disabled")
    public Result<Void> markDisabled(@PathVariable("exerciseId") String exerciseId,
                                     @RequestParam(value = "value", defaultValue = "true") boolean value) {
        exerciseService.markDisabled(exerciseId, value);
        return Results.success();
    }

    /**
     * 删除单题
     */
    @DeleteMapping("/exercises/{exerciseId}")
    public Result<Void> deleteExercise(@PathVariable("exerciseId") String exerciseId) {
        exerciseService.deleteExercise(exerciseId);
        return Results.success();
    }

    /**
     * 删除套卷（连带题目）
     */
    @DeleteMapping("/sets/{setId}")
    public Result<Void> deleteSet(@PathVariable("setId") String setId) {
        exerciseService.deleteSet(setId);
        return Results.success();
    }
}
