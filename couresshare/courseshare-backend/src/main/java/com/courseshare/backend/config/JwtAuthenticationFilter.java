package com.courseshare.backend.config;

import com.courseshare.backend.repository.AdminRepository;
import com.courseshare.backend.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.ZoneId;
import java.util.Date;
import java.util.Locale;

/**
 * 从 Authorization: Bearer <token> 解析 JWT，写入 SecurityContext。
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;

    private final UserRepository users;
    private final AdminRepository admins;

    public JwtAuthenticationFilter(JwtUtil jwtUtil, UserRepository users, AdminRepository admins) {
        this.jwtUtil = jwtUtil;
        this.users = users;
        this.admins = admins;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                var claims = jwtUtil.parse(token);
                String subject = claims.getSubject();
                String role = currentRole(subject, claims.getIssuedAt());
                if (role != null && role.equals(claims.get("role", String.class))) {
                    var auth = new UsernamePasswordAuthenticationToken(subject, null, jwtUtil.authorities(role));
                    auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            } catch (Exception ignored) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }

    private String currentRole(String subject, Date issuedAt) {
        if (subject == null || subject.isBlank()) {
            return null;
        }
        if (subject.startsWith("admin:")) {
            return admins.findById(Long.valueOf(subject.substring("admin:".length())))
                    .map(admin -> admin.getRole().toLowerCase(Locale.ROOT))
                    .filter(role -> role.equals("admin") || role.equals("super"))
                    .map(role -> "ROLE_" + role.toUpperCase(Locale.ROOT))
                    .orElse(null);
        }
        return users.findById(subject)
                .filter(user -> !Boolean.TRUE.equals(user.getBanned()))
                .filter(user -> user.getBannedAt() == null || (issuedAt != null
                        && issuedAt.toInstant().isAfter(user.getBannedAt().atZone(ZoneId.systemDefault()).toInstant())))
                .map(user -> Boolean.TRUE.equals(user.getTeacherCertified()) ? "ROLE_TEACHER" : "ROLE_USER")
                .orElse(null);
    }
}
