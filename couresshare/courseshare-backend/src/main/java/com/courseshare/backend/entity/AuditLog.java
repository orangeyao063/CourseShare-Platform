package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审计日志（对应 HENAU_OAUTH.md 第 6 节）。
 *
 * 记录：授权发起 / 回调成功 / 换 token 失败 / 拉取 userinfo 失败。
 * 禁止记录：APP_SECRET、access_token、授权 code 原文 —— 写入前统一脱敏。
 */
@Data
@Entity
@Table(name = "audit_logs")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 动作标识，如 APP_LOGIN_START / CALLBACK_SUCCESS / TOKEN_EXCHANGE_FAILED。 */
    @Column(length = 40)
    private String action;

    /** 关联用户（本地 openid），匿名阶段为空。 */
    @Column(name = "subject_openid", length = 64)
    private String subjectOpenid;

    /** 明细：如授权系统返回的完整 userinfo JSON（providerUserInfo）。 */
    @Column(columnDefinition = "TEXT")
    private String detail;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "client_ip", length = 64)
    private String clientIp;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
