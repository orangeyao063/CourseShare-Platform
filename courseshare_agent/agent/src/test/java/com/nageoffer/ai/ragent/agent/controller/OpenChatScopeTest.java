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

package com.nageoffer.ai.ragent.agent.controller;

import com.nageoffer.ai.ragent.agent.config.AgentProperties;
import com.nageoffer.ai.ragent.agent.open.OpenChatController;
import com.nageoffer.ai.ragent.agent.service.AgentChatService;
import com.nageoffer.ai.ragent.framework.context.LoginUser;
import com.nageoffer.ai.ragent.framework.context.UserContext;
import com.nageoffer.ai.ragent.infra.vlm.VlmService;
import com.nageoffer.ai.ragent.knowledge.service.CourseKbBindingService;
import com.nageoffer.ai.ragent.rag.service.KnowledgeSearchFacade;
import com.nageoffer.ai.ragent.rag.service.VisionQaService;
import com.nageoffer.ai.ragent.study.service.LearningProfileService;
import com.nageoffer.ai.ragent.user.service.ExternalUserService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OpenChatScopeTest {
    @Test
    void unboundCourseUsesOnlyTheImageAndDoesNotSearchOtherCourses() {
        AgentChatService chat = mock(AgentChatService.class);
        VlmService vlm = mock(VlmService.class);
        KnowledgeSearchFacade search = mock(KnowledgeSearchFacade.class);
        VisionQaService vision = new VisionQaService(vlm, search);
        when(vlm.describeImage(any(), eq("image/png"), contains("chapter"), eq(2048))).thenReturn("Image answer");
        ExternalUserService users = mock(ExternalUserService.class);
        when(users.ensureUser("student", null)).thenReturn(LoginUser.builder().userId("1").build());
        OpenChatController controller = new OpenChatController(chat, new AgentProperties(), users,
                mock(CourseKbBindingService.class), vision, mock(LearningProfileService.class), () -> null);

        controller.chat("student", "chapter", null, null, "unbound-course");
        controller.visionChat("student", new MockMultipartFile("image", new byte[] {1}),
                "chapter", null, "unbound-course");

        verify(vlm).describeImage(any(), eq("image/png"), contains("chapter"), eq(2048));
        verifyNoInteractions(chat, search);
        assertNull(UserContext.getUserId());
    }
}
