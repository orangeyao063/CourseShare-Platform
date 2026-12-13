package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    // ───────────── 频率限制（防批量注册 / 撞库）─────────────
    // 基于客户端 IP 的滑动窗口，纯内存实现；重启后清零，足以拦住普通机器人。
    private static final ConcurrentHashMap<String, List<Long>> ATTEMPTS = new ConcurrentHashMap<>();
    private static final int MAX_LOGIN_PER_10MIN = 12;
    private static final int MAX_REGISTER_PER_10MIN = 5;
    private static final long WINDOW_MS = 10 * 60 * 1000L;

    private void checkRate(String ip, String action, int max) {
        long now = System.currentTimeMillis();
        List<Long> list = ATTEMPTS.computeIfAbsent(ip + ":" + action, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(t -> now - t > WINDOW_MS);
            if (list.size() >= max) {
                throw new IllegalArgumentException("操作过于频繁，请 10 分钟后再试");
            }
            list.add(now);
            if (list.isEmpty()) {
                ATTEMPTS.remove(ip + ":" + action);
            }
        }
    }

    private String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    @PostMapping("/admin/login")
    public ApiResponse<Map<String, String>> adminLogin(@RequestBody Map<String, String> body,
                                                      HttpServletRequest request) {
        checkRate(clientIp(request), "admin-login", MAX_LOGIN_PER_10MIN);
        String token = authService.adminLogin(body.get("username"), body.get("password"));
        return ApiResponse.ok(Map.of("token", token));
    }

    /** 账号密码登录（H5 网页端）。 */
    @PostMapping("/login")
    public ApiResponse<Map<String, String>> login(@RequestBody Map<String, String> body,
                                                 HttpServletRequest request) {
        checkRate(clientIp(request), "login", MAX_LOGIN_PER_10MIN);
        String token = authService.passwordLogin(body.get("username"), body.get("password"));
        return ApiResponse.ok(Map.of("token", token));
    }

    /** 账号密码注册（H5 网页端）。注册成功直接返回令牌。 */
    @PostMapping("/register")
    public ApiResponse<Map<String, String>> register(@RequestBody Map<String, String> body,
                                                    HttpServletRequest request) {
        checkRate(clientIp(request), "register", MAX_REGISTER_PER_10MIN);
        String password = body.get("password");
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("密码至少 8 位");
        }
        String token = authService.register(body.get("username"), password, body.get("name"));
        return ApiResponse.ok(Map.of("token", token));
    }
}
