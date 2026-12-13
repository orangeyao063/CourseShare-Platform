package com.courseshare.backend;

import com.courseshare.backend.controller.MaterialController;
import com.courseshare.backend.entity.UploadedMaterialFile;
import com.courseshare.backend.repository.CourseRepository;
import com.courseshare.backend.repository.DownloadLogRepository;
import com.courseshare.backend.repository.MaterialRepository;
import com.courseshare.backend.repository.UploadedMaterialFileRepository;
import com.courseshare.backend.repository.UserRepository;
import com.courseshare.backend.service.MaterialIndexService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MaterialUploadSecurityTest {
    @Test
    void rejectsUnregisteredPathBeforeSavingMaterial() {
        MaterialRepository materials = mock(MaterialRepository.class);
        MaterialController controller = new MaterialController(materials, mock(CourseRepository.class),
                mock(DownloadLogRepository.class), mock(UploadedMaterialFileRepository.class),
                mock(UserRepository.class), mock(MaterialIndexService.class));
        var request = new MaterialController.CreateMaterialRequest("course", "title", "/api/files/../fixture.txt", null);

        assertThrows(IllegalArgumentException.class,
                () -> controller.create(request, new TestingAuthenticationToken("student", null, "ROLE_USER")));
        verifyNoInteractions(materials);
    }

    @Test
    void rejectsAnotherUsersUploadBeforeSavingMaterial() {
        MaterialRepository materials = mock(MaterialRepository.class);
        UploadedMaterialFileRepository uploads = mock(UploadedMaterialFileRepository.class);
        MaterialController controller = new MaterialController(materials, mock(CourseRepository.class),
                mock(DownloadLogRepository.class), uploads, mock(UserRepository.class), mock(MaterialIndexService.class));
        String url = "/api/files/202611/0123456789abcdef0123456789abcdef.pdf";
        UploadedMaterialFile file = new UploadedMaterialFile();
        file.setOwner("other-student");
        when(uploads.findById(url)).thenReturn(Optional.of(file));

        var request = new MaterialController.CreateMaterialRequest("course", "title", url, null);
        assertThrows(AccessDeniedException.class,
                () -> controller.create(request, new TestingAuthenticationToken("student", null, "ROLE_USER")));
        verifyNoInteractions(materials);
    }
}
