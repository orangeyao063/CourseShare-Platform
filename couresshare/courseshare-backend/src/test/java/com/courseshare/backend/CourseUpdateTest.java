package com.courseshare.backend;

import com.courseshare.backend.controller.CourseController;
import com.courseshare.backend.entity.Course;
import com.courseshare.backend.exception.GlobalExceptionHandler;
import com.courseshare.backend.repository.CollegeRepository;
import com.courseshare.backend.repository.CourseRepository;
import com.courseshare.backend.repository.DiscussionRepository;
import com.courseshare.backend.repository.MaterialRepository;
import com.courseshare.backend.service.MaterialIndexService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class CourseUpdateTest {
    private final CourseRepository courses = mock(CourseRepository.class);
    private final CollegeRepository colleges = mock(CollegeRepository.class);
    private final CourseController controller = new CourseController(courses, mock(MaterialRepository.class),
            mock(DiscussionRepository.class), colleges, mock(MaterialIndexService.class));

    @Test
    void assigningCollegePreservesExistingCourseFields() throws Exception {
        var course = new Course();
        var createdAt = LocalDateTime.of(2026, 11, 17, 12, 0);
        course.setId("course-seed-001");
        course.setName("数据结构与算法");
        course.setCreatedAt(createdAt);
        course.setCreatorOpenid("existing-creator");
        course.setTags("[\"演示\"]");
        course.setMaterialCount(2);
        course.setCoverLabel("数");
        when(courses.findForUpdate(course.getId())).thenReturn(Optional.of(course));
        when(colleges.existsByName("计算机学院")).thenReturn(true);
        when(courses.save(any(Course.class))).thenAnswer(call -> {
            Course stored = call.getArgument(0);
            assertEquals(createdAt, stored.getCreatedAt());
            assertEquals("existing-creator", stored.getCreatorOpenid());
            assertEquals("[\"演示\"]", stored.getTags());
            assertEquals(2, stored.getMaterialCount());
            assertEquals("数", stored.getCoverLabel());
            return stored;
        });

        MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build()
                .perform(put("/api/courses/course-seed-001").contentType("application/json")
                        .content("{\"dept\":\"计算机学院\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.name").value("数据结构与算法"))
                .andExpect(jsonPath("$.data.dept").value("计算机学院"));
    }

    @Test
    void editingCoursePersistsAndReturnsFractionalCredits() throws Exception {
        var course = new Course();
        course.setId("course-dance");
        when(courses.findForUpdate(course.getId())).thenReturn(Optional.of(course));
        when(courses.findById(course.getId())).thenReturn(Optional.of(course));
        when(courses.save(any(Course.class))).thenAnswer(call -> call.getArgument(0));
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();

        mvc.perform(put("/api/courses/course-dance").contentType("application/json")
                        .content("{\"credits\":1.5}"))
                .andExpect(jsonPath("$.data.credits").value(1.5));
        mvc.perform(get("/api/courses/course-dance"))
                .andExpect(jsonPath("$.data.credits").value(1.5));
        verify(courses).save(course);
    }

    @Test
    void creatingCoursePersistsFractionalCredits() throws Exception {
        when(courses.save(any(Course.class))).thenAnswer(call -> call.getArgument(0));
        var user = new UsernamePasswordAuthenticationToken("course-creator", null);

        MockMvcBuilders.standaloneSetup(controller).build()
                .perform(post("/api/courses").principal(user).contentType("application/json")
                        .content("{\"name\":\"舞蹈鉴赏\",\"credits\":1.25}"))
                .andExpect(jsonPath("$.data.credits").value(1.25));
    }

    @Test
    void editingMissingCourseDoesNotCreateIt() throws Exception {
        when(courses.findForUpdate("missing")).thenReturn(Optional.empty());

        MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build()
                .perform(put("/api/courses/missing").contentType("application/json")
                        .content("{\"name\":\"课程\"}"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("课程不存在"));
        verify(courses, never()).save(any());
    }
}
