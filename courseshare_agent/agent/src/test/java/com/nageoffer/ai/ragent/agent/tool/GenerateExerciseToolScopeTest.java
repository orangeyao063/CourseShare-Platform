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

package com.nageoffer.ai.ragent.agent.tool;

import com.nageoffer.ai.ragent.framework.context.CourseContext;
import com.nageoffer.ai.ragent.study.service.ExerciseGenerationService;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.tool.ToolCallParam;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GenerateExerciseToolScopeTest {
    @Test
    void usesServerCourseAndUserAcrossToolThread() {
        ExerciseGenerationService service = mock(ExerciseGenerationService.class);
        when(service.generate(any())).thenAnswer(call -> {
            ExerciseGenerationService.GenerateRequest request = call.getArgument(0);
            assertEquals("course-a", request.courseId());
            assertEquals("collection-a", CourseContext.getCollection());
            assertEquals("cs:student", request.owner());
            return new ExerciseGenerationService.GeneratedExercise("set-1", "title", "a.md", "", 0, 1, true);
        });
        ToolCallParam call = ToolCallParam.builder()
                .input(Map.of("topic", "chapter"))
                .runtimeContext(RuntimeContext.builder()
                        .put(CourseContext.RUNTIME_COURSE_ID, "course-a")
                        .put(CourseContext.RUNTIME_KEY, "collection-a")
                        .put(GenerateExerciseTool.OWNER_CONTEXT_KEY, "cs:student")
                        .build())
                .build();

        var result = new GenerateExerciseTool("test", service).callAsync(call).block();
        assertEquals(ToolResultState.SUCCESS, result.getState());
    }
}
