package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 一次性登录票据。
 *
 * 为什么需要它：本项目是 JWT 无状态鉴权（令牌放 Authorization 头），
 * 而统一授权是三段式重定向，令牌不能直接拼在 URL 上（会进浏览器历史 / Referer / 日志）。
 * 因此回调成功后只下发一个短时效、只能用一次的 ticket，由前端换取正式 JWT。
 * 这等价于文档第 2 节第 8 条「建立本系统会话」，只是载体从 Cookie Session 换成 ticket。
 */
@Data
@Entity
@Table(name = "oauth_login_tickets")
public class OauthLoginTicket {

    @Id
    @Column(length = 64)
    private String ticket;

    /** 本地 users.openid（不是 henau_openid）。 */
    @Column(name = "user_openid", length = 64)
    private String userOpenid;

    /** 换取成功后前端要跳转的页面路径。 */
    @Column(name = "target_path", length = 512)
    private String targetPath;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "consumed")
    private Boolean consumed = false;

    @Column(name = "consumed_at")
    private LocalDateTime consumedAt;
}
