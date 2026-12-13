package com.courseshare.backend;

import com.courseshare.backend.controller.AiChatController;
import com.courseshare.backend.repository.CourseRepository;
import com.courseshare.backend.service.RagentClient;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AiSpeechEndpointTest {
    private final RagentClient agent = mock(RagentClient.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new AiChatController(agent, mock(CourseRepository.class))).build();
    private final MockMultipartFile audio = new MockMultipartFile(
            "audio", "question.webm", "audio/webm", new byte[]{1, 2, 3});

    @Test
    void acceptsAuthenticatedMultipartAudio() throws Exception {
        when(agent.isEnabled()).thenReturn(true);
        when(agent.transcribe("student", audio)).thenReturn(Map.of("code", "0", "data", Map.of("text", "语音问题")));

        mvc.perform(multipart("/api/ai/transcribe").file(audio)
                        .principal(new UsernamePasswordAuthenticationToken("student", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.text").value("语音问题"));
    }

    @Test
    void rejectsUnauthenticatedAudio() throws Exception {
        when(agent.isEnabled()).thenReturn(true);

        mvc.perform(multipart("/api/ai/transcribe").file(audio))
                .andExpect(status().isUnauthorized());
        verifyNoMoreInteractions(agent);
    }
}
