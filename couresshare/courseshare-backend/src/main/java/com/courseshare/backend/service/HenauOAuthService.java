package com.courseshare.backend.service;

import com.courseshare.backend.config.HenauOAuthProperties;
import com.courseshare.backend.config.JwtUtil;
import com.courseshare.backend.entity.AuditLog;
import com.courseshare.backend.entity.OauthLoginTicket;
import com.courseshare.backend.entity.OauthStateRecord;
import com.courseshare.backend.entity.User;
import com.courseshare.backend.exception.OAuthException;
import com.courseshare.backend.oauth.HenauOAuthProvider;
import com.courseshare.backend.repository.AuditLogRepository;
import com.courseshare.backend.repository.OauthLoginTicketRepository;
import com.courseshare.backend.repository.OauthStateRecordRepository;
import com.courseshare.backend.repository.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 河南农业大学统一授权服务（按 HENAU_OAUTH.md 落地）。
 *
 * 流程：
 *   1) beginLogin：UA 分流 → 生成一次性 state 落库 → 写 state Cookie → 返回授权入口 URL
 *   2) handleCallback：校验 state + Cookie → 原子消费 → 换 access_token → 拉 userinfo
 *                     → 以 henau_openid upsert 本地用户 → 签发一次性 ticket
 *   3) exchangeTicket：ticket 换正式 JWT（令牌不进 URL）
 *
 * 判定规则（文档第 4 节）：不看 HTTP 状态码，只看响应体 status === "success"；
 * 3.4 校验接口例外，返回 {errcode, errmsg}，按 errcode == 0 判定。
 */
@Service
public class HenauOAuthService {

    private static final Logger log = LoggerFactory.getLogger(HenauOAuthService.class);

    private static final String COOKIE_STATE = "HENAU_OAUTH_STATE";
    private static final String COOKIE_PATH = "/api/auth/henau";

    private final HenauOAuthProperties props;
    private final HenauOAuthProvider provider;
    private final UserRepository userRepository;
    private final OauthStateRecordRepository stateRepository;
    private final OauthLoginTicketRepository ticketRepository;
    private final AuditLogRepository auditRepository;
    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;

    /** RestClient 懒加载，确保读取到已绑定完成的配置。 */
    private volatile RestClient restClient;

    public HenauOAuthService(HenauOAuthProperties props,
                             HenauOAuthProvider provider,
                             UserRepository userRepository,
                             OauthStateRecordRepository stateRepository,
                             OauthLoginTicketRepository ticketRepository,
                             AuditLogRepository auditRepository,
                             JwtUtil jwtUtil,
                             ObjectMapper objectMapper) {
        this.props = props;
        this.provider = provider;
        this.userRepository = userRepository;
        this.stateRepository = stateRepository;
        this.ticketRepository = ticketRepository;
        this.auditRepository = auditRepository;
        this.jwtUtil = jwtUtil;
        this.objectMapper = objectMapper;
    }

    /** 回调结果：票据 + 登录成功后要回去的前端页面。 */
    public record CallbackResult(String ticket, String targetPath) { }

    /** 票据换取结果：正式 JWT + 用户 + 目标页面。 */
    public record ExchangeResult(String token, User user, String targetPath) { }

    // ───────────────────────── 1) 发起授权 ─────────────────────────

    /**
     * 生成授权入口 URL，并写入一次性 state（同时写 Cookie 绑定浏览器会话）。
     */
    public String beginLogin(String requestedMode, String targetPath,
                             HttpServletRequest request, HttpServletResponse response) {
        if (!props.isEnabled()) {
            throw new OAuthException("统一身份认证已关闭");
        }
        if (!props.configured()) {
            throw new OAuthException("统一身份认证未配置完整（缺少 AppID / AppSecret / 回调地址）");
        }
        String ip = clientIp(request);
        String mode = provider.resolveMode(requestedMode, request.getHeader("User-Agent"));

        String stateId = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime now = LocalDateTime.now();

        OauthStateRecord record = new OauthStateRecord();
        record.setStateId(stateId);
        record.setMode(mode);
        record.setTargetPath(sanitizeTarget(targetPath));
        record.setClientIp(clip(ip, 64));
        record.setCreatedAt(now);
        record.setExpiresAt(now.plusSeconds(Math.max(30, props.getCodeMaxAgeSeconds())));
        record.setConsumed(false);
        stateRepository.save(record);

        writeStateCookie(response, stateId);
        audit("APP_LOGIN_START", null, "mode=" + mode + ", target=" + record.getTargetPath(), null, ip);
        return provider.authorizeUrl(mode, stateId);
    }

    // ───────────────────────── 2) 授权回调 ─────────────────────────

    /**
     * 处理授权回调：校验并消费 state，换取用户身份，签发一次性 ticket。
     */
    public CallbackResult handleCallback(String code, String state,
                                         HttpServletRequest request, HttpServletResponse response) {
        String ip = clientIp(request);

        if (code == null || code.isBlank()) {
            // 文档 3.1「若用户拒绝授权：不会发生重定向」——到这里说明是异常情况
            throw new OAuthException("授权未完成：未拿到授权码，请重新登录");
        }
        if (state == null || state.isBlank()) {
            throw new OAuthException("授权失败：缺少 state 参数");
        }

        String cookieState = readCookie(request, COOKIE_STATE);
        if (cookieState == null || !cookieState.equals(state)) {
            audit("CALLBACK_STATE_MISMATCH", null, null, "state 与 Cookie 不一致", ip);
            throw new OAuthException("授权校验失败：浏览器会话与 state 不匹配，请重新登录");
        }

        OauthStateRecord record = stateRepository.findById(state)
                .orElseThrow(() -> new OAuthException("授权校验失败：state 不存在或已使用"));
        if (Boolean.TRUE.equals(record.getConsumed())) {
            audit("CALLBACK_STATE_REPLAY", null, null, "state 已被消费", ip);
            throw new OAuthException("授权链接已使用，请重新登录");
        }
        if (record.getExpiresAt() != null && record.getExpiresAt().isBefore(LocalDateTime.now())) {
            audit("CALLBACK_STATE_EXPIRED", null, null, "state 已过期", ip);
            throw new OAuthException("授权已超时，请重新登录");
        }

        // 原子消费：返回 0 说明并发回调里已被用掉，直接拒绝（防重放）
        if (stateRepository.markConsumed(state, LocalDateTime.now()) == 0) {
            audit("CALLBACK_STATE_REPLAY", null, null, "state 并发消费失败", ip);
            throw new OAuthException("授权链接已使用，请重新登录");
        }
        clearStateCookie(response);

        JsonNode tokenData = exchangeCode(code, ip);
        String accessToken = text(tokenData, "access_token");
        String henauOpenid = text(tokenData, "henau_openid");
        if (accessToken.isBlank()) {
            throw new OAuthException("授权失败：授权服务未返回 access_token");
        }

        JsonNode userinfo = fetchUserinfo(accessToken, henauOpenid, ip);
        if (henauOpenid.isBlank()) {
            henauOpenid = text(userinfo, "henau_openid");
        }
        if (henauOpenid.isBlank()) {
            throw new OAuthException("授权失败：未获取到 henau_openid");
        }

        if (props.isVerifyAccessToken()) {
            verifyAccessToken(accessToken, henauOpenid, ip);
        }

        User existing = userRepository.findByHenauOpenid(henauOpenid).orElse(null);
        if (existing != null && Boolean.TRUE.equals(existing.getBanned())) {
            String reason = existing.getBannedReason() == null ? "" : "：" + existing.getBannedReason();
            audit("CALLBACK_BANNED", existing.getOpenid(), null, "账号已封禁", ip);
            throw new OAuthException("该账号已被封禁" + reason);
        }

        User user = upsertUser(existing, henauOpenid, userinfo);
        audit("CALLBACK_SUCCESS", user.getOpenid(), userinfo.toString(), null, ip);

        String ticket = issueTicket(user.getOpenid(), record.getTargetPath());
        return new CallbackResult(ticket, record.getTargetPath());
    }

    // ───────────────────────── 3) 票据换 JWT ─────────────────────────

    /**
     * 用一次性 ticket 换取正式令牌。ticket 只能成功使用一次。
     */
    public ExchangeResult exchangeTicket(String ticketValue) {
        if (ticketValue == null || ticketValue.isBlank()) {
            throw new OAuthException("缺少登录票据");
        }
        OauthLoginTicket ticket = ticketRepository.findById(ticketValue)
                .orElseThrow(() -> new OAuthException("登录票据无效，请重新登录"));
        if (Boolean.TRUE.equals(ticket.getConsumed())) {
            throw new OAuthException("登录票据已使用，请重新登录");
        }
        if (ticket.getExpiresAt() != null && ticket.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new OAuthException("登录票据已过期，请重新登录");
        }
        if (ticketRepository.markConsumed(ticketValue, LocalDateTime.now()) == 0) {
            throw new OAuthException("登录票据已使用，请重新登录");
        }

        User user = userRepository.findById(ticket.getUserOpenid())
                .orElseThrow(() -> new OAuthException("用户不存在，请重新登录"));
        if (user.getHenauOpenid() == null || user.getHenauOpenid().isBlank()) {
            throw new OAuthException("统一授权绑定已失效，请重新登录");
        }
        if (Boolean.TRUE.equals(user.getBanned())) {
            throw new OAuthException("该账号已被封禁");
        }

        String role = Boolean.TRUE.equals(user.getTeacherCertified()) ? "ROLE_TEACHER" : "ROLE_USER";
        String token = jwtUtil.generateToken(user.getOpenid(), role);
        return new ExchangeResult(token, user, ticket.getTargetPath());
    }

    // ───────────────────────── 第三方接口调用 ─────────────────────────

    /** 3.2 用 code 换 access_token（判定 status === "success"）。 */
    private JsonNode exchangeCode(String code, String ip) {
        try {
            JsonNode root = getJson(provider.accessTokenUrl(code));
            return requireSuccess(root, "换取访问令牌失败");
        } catch (OAuthException e) {
            audit("TOKEN_EXCHANGE_FAILED", null, null, e.getMessage(), ip);
            throw e;
        }
    }

    /** 3.3 拉取用户信息。 */
    private JsonNode fetchUserinfo(String accessToken, String henauOpenid, String ip) {
        try {
            JsonNode root = getJson(provider.userinfoUrl(accessToken, henauOpenid));
            return requireSuccess(root, "拉取用户信息失败");
        } catch (OAuthException e) {
            audit("USERINFO_FETCH_FAILED", null, null, e.getMessage(), ip);
            throw e;
        }
    }

    /** 3.4 校验 access_token（可选）：该接口响应是 {errcode, errmsg}，与其它接口规则不同。 */
    private void verifyAccessToken(String accessToken, String henauOpenid, String ip) {
        try {
            JsonNode root = getJson(provider.authCheckUrl(accessToken, henauOpenid));
            int errcode = root.path("errcode").asInt(-1);
            if (errcode != 0) {
                String msg = root.path("errmsg").asText("令牌校验未通过");
                audit("TOKEN_VERIFY_FAILED", null, null, msg, ip);
                throw new OAuthException("授权令牌校验失败：" + msg);
            }
        } catch (OAuthException e) {
            throw e;
        }
    }

    private JsonNode getJson(String url) {
        try {
            String body = client().get().uri(URI.create(url)).retrieve().body(String.class);
            if (body == null || body.isBlank()) {
                throw new OAuthException("统一授权服务返回空响应");
            }
            return objectMapper.readTree(body);
        } catch (RestClientException e) {
            // 绝不能把原始异常信息带出去：URL 里含 appid / secret / code
            log.warn("调用统一授权服务失败: {}", e.getClass().getSimpleName());
            throw new OAuthException("无法连接统一授权服务，请稍后重试");
        } catch (JsonProcessingException e) {
            throw new OAuthException("统一授权服务返回了无法解析的内容");
        }
    }

    /** 文档第 4 节：以响应体 status === "success" 判定，错误信息从 data 解析。 */
    private JsonNode requireSuccess(JsonNode root, String prefix) {
        if (root == null) {
            throw new OAuthException(prefix + "：授权服务无响应");
        }
        String status = root.path("status").asText("");
        if (!"success".equalsIgnoreCase(status)) {
            String msg = extractError(root);
            throw new OAuthException(prefix + (msg.isBlank() ? "" : "：" + msg));
        }
        return root.path("data");
    }

    private String extractError(JsonNode root) {
        JsonNode data = root.path("data");
        for (String field : new String[]{"message", "msg", "errmsg", "error", "error_description"}) {
            String v = data.path(field).asText("");
            if (!v.isBlank()) return v;
            String r = root.path(field).asText("");
            if (!r.isBlank()) return r;
        }
        if (data.isTextual()) return data.asText("");
        return "";
    }

    // ───────────────────────── 本地用户 upsert ─────────────────────────

    /**
     * 以 henau_openid 为稳定主键 upsert（文档第 5 节）。
     * user_number / user_name / user_status 每次登录都刷新；user_number 只作为学号展示，不作主键。
     */
    private User upsertUser(User existing, String henauOpenid, JsonNode userinfo) {
        LocalDateTime now = LocalDateTime.now();
        String userName = clip(text(userinfo, "user_name"), 60);
        String userNumber = clip(text(userinfo, "user_number"), 40);
        String userStatus = String.valueOf(userinfo.path("user_status").asInt(0));

        User user = existing;
        if (user == null) {
            user = new User();
            user.setOpenid(localOpenidFor(henauOpenid));
            user.setRole("student");
            user.setAvatar("");
            user.setIsMock(false);
            user.setBanned(false);
            user.setTeacherCertified(false);
            user.setTeacherPending(false);
            user.setCreatedAt(now);
        }

        user.setHenauOpenid(henauOpenid);
        user.setVerifiedSchool(true);
        user.setRealName(userName == null || userName.isBlank() ? null : userName);
        if (userName != null && !userName.isBlank()) {
            user.setName(userName);
        }
        user.setStudentId(userNumber == null || userNumber.isBlank() ? null : userNumber);
        user.setSchoolStatus(userStatus);
        // 文档第 8 节：统一授权创建 / 绑定的用户禁用本地登录
        user.setUsername(null);
        user.setPasswordHash(null);
        user.setUpdatedAt(now);
        return userRepository.save(user);
    }

    /**
     * 本地 openid：统一授权用户统一用 h_ 前缀，避免与账号密码用户的 u_<uuid> 冲突。
     * users.openid 是主键（VARCHAR 64），超长时截断。
     */
    private String localOpenidFor(String henauOpenid) {
        String candidate = "h_" + henauOpenid;
        if (candidate.length() > 64) {
            candidate = candidate.substring(0, 64);
        }
        if (userRepository.existsById(candidate)) {
            // 极端情况：主键被历史数据占用，加随机后缀兜底
            String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            String base = "h_" + henauOpenid;
            int max = 64 - 1 - suffix.length();
            if (base.length() > max) {
                base = base.substring(0, max);
            }
            candidate = base + "_" + suffix;
        }
        return candidate;
    }

    private String issueTicket(String userOpenid, String targetPath) {
        String value = UUID.randomUUID().toString().replace("-", "");
        OauthLoginTicket ticket = new OauthLoginTicket();
        ticket.setTicket(value);
        ticket.setUserOpenid(userOpenid);
        ticket.setTargetPath(targetPath);
        ticket.setCreatedAt(LocalDateTime.now());
        ticket.setExpiresAt(LocalDateTime.now().plusSeconds(Math.max(30, props.getTicketMaxAgeSeconds())));
        ticket.setConsumed(false);
        ticketRepository.save(ticket);
        return value;
    }

    // ───────────────────────── 前端跳转 URL ─────────────────────────

    /** 回调后跳前端登录落地页：{frontendBase}#{landing}?henau_ticket=xxx */
    public String frontendUrl(String paramName, String value) {
        String base = props.getFrontendBase() == null || props.getFrontendBase().isBlank()
                ? "/h5/" : props.getFrontendBase();
        if (!base.endsWith("/")) {
            base = base + "/";
        }
        String landing = props.getFrontendLanding() == null || props.getFrontendLanding().isBlank()
                ? "/pages/welcome/welcome" : props.getFrontendLanding();
        if (!landing.startsWith("/")) {
            landing = "/" + landing;
        }
        String sep = landing.contains("?") ? "&" : "?";
        return base + "#" + landing + sep + paramName + "="
                + URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    // ───────────────────────── 工具方法 ─────────────────────────

    private RestClient client() {
        RestClient local = restClient;
        if (local == null) {
            synchronized (this) {
                if (restClient == null) {
                    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
                    factory.setConnectTimeout(props.getConnectTimeoutMs());
                    factory.setReadTimeout(props.getReadTimeoutMs());
                    restClient = RestClient.builder().requestFactory(factory).build();
                }
                local = restClient;
            }
        }
        return local;
    }

    /**
     * 只接受 uni-app 页面相对路径（如 /pages/index/index?id=1），
     * 拒绝任何带协议、双斜杠、反斜杠或换行的值，避免开放重定向。
     */
    private String sanitizeTarget(String target) {
        if (target == null) {
            return null;
        }
        String t = target.trim();
        if (t.isEmpty() || t.length() > 500) {
            return null;
        }
        if (!t.startsWith("/")) {
            t = "/" + t;
        }
        if (!t.startsWith("/pages/")) {
            return null;
        }
        if (t.contains("://") || t.contains("//") || t.contains("\\")
                || t.contains("\r") || t.contains("\n")) {
            return null;
        }
        return t;
    }

    private void writeStateCookie(HttpServletResponse response, String stateId) {
        boolean secure = props.getRedirectUri() != null && props.getRedirectUri().startsWith("https://");
        StringBuilder sb = new StringBuilder();
        sb.append(COOKIE_STATE).append('=').append(stateId)
                .append("; Path=").append(COOKIE_PATH)
                .append("; Max-Age=").append(Math.max(30, props.getCodeMaxAgeSeconds()))
                .append("; HttpOnly; SameSite=Lax");
        if (secure) {
            sb.append("; Secure");
        }
        response.addHeader("Set-Cookie", sb.toString());
    }

    private void clearStateCookie(HttpServletResponse response) {
        boolean secure = props.getRedirectUri() != null && props.getRedirectUri().startsWith("https://");
        StringBuilder sb = new StringBuilder();
        sb.append(COOKIE_STATE).append("=; Path=").append(COOKIE_PATH)
                .append("; Max-Age=0; HttpOnly; SameSite=Lax");
        if (secure) {
            sb.append("; Secure");
        }
        response.addHeader("Set-Cookie", sb.toString());
    }

    private String readCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    /** 审计日志：失败不影响主流程（文档第 6 节）。 */
    private void audit(String action, String subjectOpenid, String detail, String error, String ip) {
        try {
            AuditLog entry = new AuditLog();
            entry.setAction(action);
            entry.setSubjectOpenid(clip(subjectOpenid, 64));
            entry.setDetail(clip(detail, 20000));
            entry.setErrorMessage(clip(error, 500));
            entry.setClientIp(clip(ip, 64));
            entry.setCreatedAt(LocalDateTime.now());
            auditRepository.save(entry);
        } catch (Exception e) {
            log.warn("写审计日志失败: {}", e.getClass().getSimpleName());
        }
    }

    private String text(JsonNode node, String field) {
        if (node == null) {
            return "";
        }
        return node.path(field).asText("");
    }

    private String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
