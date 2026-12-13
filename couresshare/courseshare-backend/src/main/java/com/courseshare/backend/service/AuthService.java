package com.courseshare.backend.service;

import com.courseshare.backend.config.JwtUtil;
import com.courseshare.backend.entity.Admin;
import com.courseshare.backend.entity.User;
import com.courseshare.backend.repository.AdminRepository;
import com.courseshare.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * 认证服务：
 * - 管理员：账号 + 密码（BCrypt 校验）登录，签发 ROLE_ADMIN/ROLE_SUPER 令牌。
 * - 普通用户：账号 + 密码（BCrypt 校验）登录 / 注册，签发 subject=openid 的令牌。
 *
 * 注：User 主键为 openid（账号密码用户为 u_<uuid>），JwtAuthenticationFilter 只解析 subject 不查库，
 * 因此普通用户令牌的 subject 必须是 openid（注册时生成 u_<uuid>），不能是 username。
 */
@Service
public class AuthService {

    private final AdminRepository adminRepository;
    private final UserRepository userRepository;
    private final JwtUtil jwtUtil;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthService(AdminRepository adminRepository,
                      UserRepository userRepository,
                      JwtUtil jwtUtil) {
        this.adminRepository = adminRepository;
        this.userRepository = userRepository;
        this.jwtUtil = jwtUtil;
    }

    public String adminLogin(String username, String password) {
        Admin admin = adminRepository.findByUsername(username);
        if (admin == null || !encoder.matches(password, admin.getPasswordHash())) {
            throw new IllegalArgumentException("用户名或密码错误");
        }
        admin.setLastLoginAt(LocalDateTime.now());
        adminRepository.save(admin);
        String role = "ROLE_" + admin.getRole().toUpperCase();
        return jwtUtil.generateToken("admin:" + admin.getId(), role);
    }

    /**
     * 账号密码登录（H5 网页端）。
     * 校验账号与 BCrypt 哈希；令牌 subject 为 openid，
     * teacherCertified 为真则角色为 ROLE_TEACHER，否则 ROLE_USER。
     */
    public String passwordLogin(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new IllegalArgumentException("账号或密码不能为空");
        }
        User user = userRepository.findByUsername(username).orElse(null);
        if (user == null || user.getPasswordHash() == null
                || !encoder.matches(password, user.getPasswordHash())) {
            throw new IllegalArgumentException("账号或密码错误");
        }
        if (Boolean.TRUE.equals(user.getBanned())) {
            throw new IllegalArgumentException("该账号已被封禁");
        }
        String role = user.getTeacherCertified() ? "ROLE_TEACHER" : "ROLE_USER";
        return jwtUtil.generateToken(user.getOpenid(), role);
    }

    /**
     * 账号密码注册：生成 openid（u_<uuid>）、BCrypt 哈希密码、默认 student 角色。
     * 注册成功直接签发令牌（subject=openid），前端无需再走登录。
     */
    public String register(String username, String password, String name) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("账号不能为空");
        }
        if (password == null || password.length() < 6) {
            throw new IllegalArgumentException("密码长度至少为 6 位");
        }
        if (userRepository.findByUsername(username).isPresent()) {
            throw new IllegalArgumentException("该账号已被注册");
        }
        User user = new User();
        user.setOpenid("u_" + UUID.randomUUID().toString().replace("-", ""));
        user.setUsername(username);
        user.setPasswordHash(encoder.encode(password));
        user.setName(name != null && !name.isBlank() ? name : username);
        user.setRole("student");
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        userRepository.save(user);
        return jwtUtil.generateToken(user.getOpenid(), "ROLE_USER");
    }
}
