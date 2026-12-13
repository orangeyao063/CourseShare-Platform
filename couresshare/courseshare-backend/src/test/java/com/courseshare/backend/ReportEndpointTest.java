package com.courseshare.backend;

import com.courseshare.backend.controller.ReportController;
import com.courseshare.backend.entity.Material;
import com.courseshare.backend.entity.Report;
import com.courseshare.backend.exception.GlobalExceptionHandler;
import com.courseshare.backend.repository.MaterialRepository;
import com.courseshare.backend.repository.ReportRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReportEndpointTest {
    @Test
    void acceptsCoursePageReportAndSetsServerOwnedFields() throws Exception {
        ReportRepository reports = mock(ReportRepository.class);
        MaterialRepository materials = mock(MaterialRepository.class);
        var material = new Material();
        material.setTitle("Stored course material");
        when(materials.findById("m1")).thenReturn(Optional.of(material));
        when(reports.save(any(Report.class))).thenAnswer(invocation -> invocation.getArgument(0));
        var mvc = MockMvcBuilders.standaloneSetup(new ReportController(reports, materials))
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        mvc.perform(post("/api/reports")
                        .principal(new UsernamePasswordAuthenticationToken("student", null))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"targetType":"material","targetId":"m1",
                                "targetTitle":"Course page title","reason":"Incorrect material"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.reporterOpenid").value("student"))
                .andExpect(jsonPath("$.data.targetTitle").value("Stored course material"))
                .andExpect(jsonPath("$.data.status").value("pending"))
                .andExpect(jsonPath("$.data.handled").value(false))
                .andExpect(jsonPath("$.data.createdAt").exists());
    }
}
