package com.courseshare.backend.controller;

import com.courseshare.backend.config.HenauOAuthProperties;
import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.exception.OAuthException;
import com.courseshare.backend.service.HenauOAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 河南农业大学统一授权入口（对应 HENAU_OAUTH.md 第 3 节）。
 *
 * 端点（均已在 SecurityConfig 的 /api/auth/** 白名单内）：
 *   GET  /api/auth/henau/status    前端探测是否启用
 *   GET  /api/auth/henau/login     发起授权（302 到授权服务）
 *   GET  /api/auth/henau/callback  授权回调（302 回前端并带上一次性 ticket）
 *   POST /api/auth/henau/exchange  ticket → 正式 JWT
 *
 * 说明：本项目为 JWT 无状态鉴权，因此回调不在 URL 上直接带令牌，
 * 而是带一个短时效、只能用一次的 ticket，由前端换取 JWT。
 */
@RestController
@RequestMapping("/api/auth/henau")
public class HenauOAuthController {

    private static final Logger log = LoggerFactory.getLogger(HenauOAuthController.class);

    private final HenauOAuthService oauthService;
    private final HenauOAuthProperties props;

    public HenauOAuthController(HenauOAuthService oauthService, HenauOAuthProperties props) {
        this.oauthService = oauthService;
        this.props = props;
    }

    /** 前端用于决定是否展示「统一身份认证登录」按钮。 */
    @GetMapping("/status")
    public ApiResponse<Map<String, Object>> status() {
        return ApiResponse.ok(Map.of(
                "enabled", props.isEnabled() && props.configured(),
                "provider", "henau",
                "baseUrl", props.getBaseUrl()
        ));
    }

    /** 发起授权：按 UA 分流模式，302 到 HENAU 授权页。 */
    @GetMapping("/login")
    public void login(@RequestParam(required = false) String mode,
                      @RequestParam(required = false) String target,
                      HttpServletRequest request,
                      HttpServletResponse response) throws IOException {
        try {
            String url = oauthService.beginLogin(mode, target, request, response);
            redirect(response, url);
        } catch (OAuthException e) {
            redirect(response, oauthService.frontendUrl("henau_error", e.getMessage()));
        }
    }

    /** 授权回调：校验 state → 换 token → 拉 userinfo → 签发 ticket。 */
    @GetMapping("/callback")
    public void callback(@RequestParam(required = false) String code,
                         @RequestParam(required = false) String state,
                         HttpServletRequest request,
                         HttpServletResponse response) throws IOException {
        try {
            HenauOAuthService.CallbackResult result = oauthService.handleCallback(code, state, request, response);
            StringBuilder url = new StringBuilder(oauthService.frontendUrl("henau_ticket", result.ticket()));
            if (result.targetPath() != null) {
                url.append("&henau_target=")
                        .append(URLEncoder.encode(result.targetPath(), StandardCharsets.UTF_8));
            }
            redirect(response, url.toString());
        } catch (OAuthException e) {
            redirect(response, oauthService.frontendUrl("henau_error", e.getMessage()));
        } catch (Exception e) {
            log.warn("统一授权回调失败: {}", e.getClass().getSimpleName());
            redirect(response, oauthService.frontendUrl("henau_error", "统一授权登录失败，请稍后重试"));
        }
    }

    /** 票据换令牌：只接受一次性 ticket，返回 { token, user, target }。 */
    @PostMapping("/exchange")
    public ApiResponse<Map<String, Object>> exchange(@RequestBody Map<String, String> body) {
        HenauOAuthService.ExchangeResult result =
                oauthService.exchangeTicket(body == null ? null : body.get("ticket"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", result.token());
        data.put("user", result.user());
        data.put("target", result.targetPath());
        return ApiResponse.ok(data);
    }

    /**
     * 用 setHeader 而不是 sendRedirect：
     * sendRedirect 会把相对地址规范成绝对地址，反向代理后可能拼出内网 host。
     */
    private void redirect(HttpServletResponse response, String location) throws IOException {
        response.setStatus(HttpServletResponse.SC_FOUND);
        response.setHeader("Location", location);
        response.flushBuffer();
    }
}
