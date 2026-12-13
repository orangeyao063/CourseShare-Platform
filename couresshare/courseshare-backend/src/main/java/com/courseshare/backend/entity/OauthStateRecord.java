package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 授权 state 记录（对应 HENAU_OAUTH.md 第 2 节第 4、5 条）：
 * 发起授权时写入，回调时校验并消费，保证一次性、防重放。
 */
@Data
@Entity
@Table(name = "oauth_state_records")
public class OauthStateRecord {

    /** state_id（UUID），同时作为数据库主键与 state 参数值。 */
    @Id
    @Column(name = "state_id", length = 64)
    private String stateId;

    /** APP_INTERNAL / WEB_QR */
    @Column(length = 20)
    private String mode;

    /** 登录成功后要跳回的前端页面（uni-app hash 路由，已做白名单校验）。 */
    @Column(name = "target_path", length = 512)
    private String targetPath;

    @Column(name = "client_ip", length = 64)
    private String clientIp;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @Column(name = "consumed")
    private Boolean consumed = false;

    @Column(name = "consumed_at")
    private LocalDateTime consumedAt;
}
