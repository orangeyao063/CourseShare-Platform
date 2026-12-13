package com.courseshare.backend;

import com.courseshare.backend.config.JwtAuthenticationFilter;
import com.courseshare.backend.config.JwtUtil;
import com.courseshare.backend.controller.AdminController.CourseImport;
import com.courseshare.backend.controller.DiscussionController;
import com.courseshare.backend.entity.Discussion;
import com.courseshare.backend.entity.DiscussionReply;
import com.courseshare.backend.entity.User;
import com.courseshare.backend.repository.AdminRepository;
import com.courseshare.backend.repository.DiscussionReplyRepository;
import com.courseshare.backend.repository.DiscussionRepository;
import com.courseshare.backend.repository.UserRepository;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class LogicRegressionTest {
    @Test
    void restoresAccessWithNewTokenButRejectsTokenFromBeforeBan() throws Exception {
        UserRepository users = mock(UserRepository.class);
        JwtUtil jwt = new JwtUtil("test-only-key-logic-regression-tests-1234567890", 60000);
        var filter = new JwtAuthenticationFilter(jwt, users, mock(AdminRepository.class));
        User user = new User();
        user.setBannedAt(LocalDateTime.now().minusMinutes(1));
        when(users.findById("u1")).thenReturn(Optional.of(user));
        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + jwt.generateToken("u1", "ROLE_USER"));
        try {
            filter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                    assertEquals("u1", SecurityContextHolder.getContext().getAuthentication().getName()));
            SecurityContextHolder.clearContext();
            user.setBannedAt(LocalDateTime.now().plusSeconds(1));
            filter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                    assertNull(SecurityContextHolder.getContext().getAuthentication()));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void replyInheritsPostCourseAndUsesAuthenticatedAuthor() {
        DiscussionRepository posts = mock(DiscussionRepository.class);
        DiscussionReplyRepository replies = mock(DiscussionReplyRepository.class);
        UserRepository users = mock(UserRepository.class);
        var controller = new DiscussionController(posts, replies, users);
        var author = new User();
        author.setName("注册用户");
        var post = new Discussion();
        post.setId("post");
        post.setCourseId("course");
        when(posts.findForReplyUpdate("post")).thenReturn(Optional.of(post));
        when(users.findById("user")).thenReturn(Optional.of(author));
        when(replies.save(any(DiscussionReply.class))).thenAnswer(call -> call.getArgument(0));

        var result = controller.createReply(new DiscussionController.CreateReplyRequest("post", "回复内容", null),
                new UsernamePasswordAuthenticationToken("user", null, List.of())).getData();
        assertEquals("course", result.getCourseId());
        assertEquals("user", result.getAuthorId());
        assertEquals("注册用户", result.getAuthorName());
        assertEquals(1, post.getReplyCount());
    }

    @Test
    void emptyCourseImportFailsValidation() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertFalse(factory.getValidator().validate(new CourseImport(List.of())).isEmpty());
        }
    }
}
