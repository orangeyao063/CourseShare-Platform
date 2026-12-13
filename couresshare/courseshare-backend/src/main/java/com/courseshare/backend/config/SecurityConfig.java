package com.courseshare.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter) {
        this.jwtFilter = jwtFilter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // 完全公开：登录/注册、学院、语录轮播、静态资源
                .requestMatchers(
                    "/api/auth/**",
                    "/api/public/**",
                    "/api/colleges",
                    "/api/quotes/rotation",
                    "/api/files/**",
                    "/uploads/**",
                    "/error",
                    "/actuator/health"
                ).permitAll()
                // 文件上传需登录（下载走公开的 /uploads/**）
                .requestMatchers(HttpMethod.POST, "/api/uploads").authenticated()
                // 课程 / 资料：读公开（GET），写需登录（POST/PUT/DELETE）
                .requestMatchers(HttpMethod.GET, "/api/materials/mine").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/courses/**", "/api/materials/**").permitAll()
                // 下载计数：资料文件本身是公开可下载的，游客下载也要计数（接口内做 60 秒同 IP 去重防刷）
                .requestMatchers(HttpMethod.POST, "/api/materials/*/download").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/courses/**", "/api/materials/**").authenticated()
                .requestMatchers(HttpMethod.PUT, "/api/courses/**", "/api/materials/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER")
                .requestMatchers(HttpMethod.DELETE, "/api/courses/**", "/api/materials/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER")
                // 公告：读公开（GET），写需 ADMIN/SUPER
                .requestMatchers(HttpMethod.GET, "/api/notices", "/api/notices/**").permitAll()
                .requestMatchers("/api/notices", "/api/notices/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER")
                // 语录：读公开（GET），写需 ADMIN/SUPER（管理端「添加语录」走 POST /api/quotes）
                .requestMatchers(HttpMethod.GET, "/api/quotes", "/api/quotes/**").permitAll()
                .requestMatchers("/api/quotes", "/api/quotes/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER")
                // 意见反馈：用户提交只需登录；管理端查看列表 / 标记状态需 ADMIN/SUPER
                .requestMatchers(HttpMethod.POST, "/api/feedback").authenticated()
                .requestMatchers("/api/feedback", "/api/feedback/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER")
                // 举报：用户提交只需登录；查看 / 处理需 ADMIN/SUPER
                .requestMatchers(HttpMethod.POST, "/api/reports").authenticated()
                .requestMatchers("/api/reports", "/api/reports/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER")
                // 管理端全部需要 ADMIN/SUPER
                .requestMatchers(HttpMethod.DELETE, "/api/admin/admins/*").hasAuthority("ROLE_SUPER")
                .requestMatchers("/api/admin/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_SUPER")
                // 其余需要登录（用户或管理员）
                .anyRequest().authenticated()
            )
            // 区分「未登录/令牌失效」与「已登录但权限不足」：
            // 401 → 前端清 token 回登录页；403 → 提示没有管理权限
            // 用 setStatus + JSON body（不用 sendError，避免触发 /error 二次分派又变 401）
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"code\":401,\"message\":\"未登录或登录已过期\"}");
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"code\":403,\"message\":\"当前账号没有该操作权限\"}");
                })
            )
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
