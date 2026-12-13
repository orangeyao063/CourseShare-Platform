package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.User;
import com.courseshare.backend.repository.UserRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 当前登录用户相关。subject 为 openid（H5 登录）或 admin:<id>。
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository userRepository;

    public UserController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/me")
    public ApiResponse<User> me() {
        String subject = SecurityContextHolder.getContext().getAuthentication().getName();
        if (subject == null || subject.startsWith("admin:")) return ApiResponse.ok();
        return ApiResponse.ok(userRepository.findById(subject).orElse(null));
    }

    /** 仅允许白名单字段：昵称与头像。 */
    @PatchMapping("/me")
    public ApiResponse<User> patch(@RequestBody Map<String, String> body) {
        String subject = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.findById(subject).orElse(null);
        if (user == null) return ApiResponse.ok();
        if (body.containsKey("name")) user.setName(body.get("name"));
        if (body.containsKey("avatar")) user.setAvatar(body.get("avatar"));
        user.setUpdatedAt(LocalDateTime.now());
        return ApiResponse.ok(userRepository.save(user));
    }
}
