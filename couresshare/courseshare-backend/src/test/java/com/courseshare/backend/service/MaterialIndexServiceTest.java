package com.courseshare.backend.service;

import com.courseshare.backend.entity.Material;
import com.courseshare.backend.repository.CourseRepository;
import com.courseshare.backend.repository.MaterialRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaterialIndexServiceTest {
    @Test
    void uploadedDocumentIsReadyOnlyAfterAgentReportsSuccess() {
        MaterialRepository materials = mock(MaterialRepository.class);
        RagentClient agent = mock(RagentClient.class);
        MaterialIndexService service = new MaterialIndexService(materials, mock(CourseRepository.class), agent,
                new TransactionTemplate(mock(PlatformTransactionManager.class)));
        Material material = new Material();
        material.setId("material");
        material.setCourseId("course");
        material.setUploaderOpenid("student");
        when(agent.isEnabled()).thenReturn(true);
        service.prepare(material);
        String docId = material.getAgentDocId();

        when(materials.findPendingIndexIds(PageRequest.of(0, 25))).thenReturn(List.of("material"));
        when(materials.findForIndexUpdate("material")).thenReturn(Optional.of(material));
        when(agent.documentStatus("student", docId)).thenReturn("pending", "running", "success");

        service.poll();
        verify(agent).startDocumentIndex("student", "course", docId);
        assertEquals("INDEXING", material.getIndexStatus());

        service.poll();
        assertEquals("INDEXING", material.getIndexStatus());

        service.poll();
        assertEquals("SUCCESS", material.getIndexStatus());
    }
}
