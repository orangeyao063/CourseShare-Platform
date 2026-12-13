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

package com.nageoffer.ai.ragent.study;

import cn.hutool.json.JSONObject;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nageoffer.ai.ragent.framework.exception.ServiceException;
import com.nageoffer.ai.ragent.study.dao.entity.ExerciseAttemptDO;
import com.nageoffer.ai.ragent.study.dao.entity.ExerciseDO;
import com.nageoffer.ai.ragent.study.dao.mapper.ExerciseAttemptMapper;
import com.nageoffer.ai.ragent.study.dao.mapper.ExerciseMapper;
import com.nageoffer.ai.ragent.study.dao.mapper.UserWeaknessMapper;
import com.nageoffer.ai.ragent.study.service.AttemptService.AttemptItem;
import com.nageoffer.ai.ragent.study.service.ExerciseService;
import com.nageoffer.ai.ragent.study.service.impl.AttemptServiceImpl;
import com.nageoffer.ai.ragent.study.support.ExerciseJson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AttemptLogicTest {
    @Test
    void normalizesFullMultiAnswerAfterShuffling() {
        var raw = new JSONObject().set("type", "multiple").set("stem", "选择水果")
                .set("options", List.of("苹果", "白菜", "橙子"))
                .set("answers", List.of("苹果", "橙子"));
        var exercise = ExerciseJson.normalize(raw);
        assertNotNull(exercise);
        var options = exercise.getJSONArray("options");
        var answers = ExerciseJson.parseIndexes(exercise.getJSONArray("answerIndexes").toString());
        assertEquals(2, answers.size());
        assertTrue(answers.stream().map(options::getStr).toList().containsAll(List.of("苹果", "橙子")));
    }

    @Test
    void scoresCompleteChoicesAndReturnsRecordedResultOnRetry() {
        var exercises = mock(ExerciseMapper.class);
        var attempts = mock(ExerciseAttemptMapper.class);
        var weakness = mock(UserWeaknessMapper.class);
        var sets = mock(ExerciseService.class);
        var service = new AttemptServiceImpl(exercises, attempts, weakness, sets, new ObjectMapper());
        when(sets.getCourseId("set")).thenReturn("course");
        when(exercises.selectById("question")).thenReturn(ExerciseDO.builder()
                .id("question").setId("set").type("multi").options("[\"甲\",\"乙\",\"丙\"]")
                .answerIndexes("[0,2]").kp("knowledge").build());
        when(attempts.reserveSubmission(eq("user"), eq("submission-id-123"), anyString())).thenReturn(1, 0);
        when(attempts.reserveMasteryCredit("user", "question")).thenReturn(1);
        doAnswer(call -> {
            when(attempts.findSubmissionResult(eq("user"), eq("submission-id-123"), anyString()))
                    .thenReturn(call.getArgument(2));
            return null;
        }).when(attempts).completeSubmission(eq("user"), eq("submission-id-123"), anyString());

        var result = service.record("user", "set", "submission-id-123",
                List.of(new AttemptItem("question", null, List.of(2, 0))));
        assertEquals(1, result.correctCount());
        assertEquals(result, service.record("user", "set", "submission-id-123",
                List.of(new AttemptItem("question", null, List.of(0, 2)))));
        verify(attempts, times(1)).insert(any(ExerciseAttemptDO.class));
        verify(weakness, times(1)).recordAnswer("user", "course", "knowledge", 1);
        when(attempts.reserveSubmission(eq("user"), eq("submission-id-124"), anyString())).thenReturn(1);
        when(attempts.reserveMasteryCredit("user", "question")).thenReturn(0);
        assertEquals(0, service.record("user", "set", "submission-id-124",
                List.of(new AttemptItem("question", null, List.of(0)))).correctCount());
        verifyNoMoreInteractions(weakness);
    }

    @Test
    void duplicateQuestionsRejectEntireBatch() {
        var attempts = mock(ExerciseAttemptMapper.class);
        var sets = mock(ExerciseService.class);
        var service = new AttemptServiceImpl(mock(ExerciseMapper.class), attempts,
                mock(UserWeaknessMapper.class), sets, new ObjectMapper());
        var item = new AttemptItem("question", 0, null);
        assertThrows(ServiceException.class, () -> service.record("user", "set", "submission-id-123", List.of(item, item)));
        verifyNoInteractions(attempts);
    }
}
