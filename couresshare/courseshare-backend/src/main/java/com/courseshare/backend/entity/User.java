package com.courseshare.backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "users")
public class User {
    @Id
    @Column(name = "openid", length = 64)
    private String openid;

    @Column(length = 60)
    private String name = "";

    @Column(length = 512)
    private String avatar = "";

    @Column(length = 20)
    private String role = "student";       // student / teacher

    @Column(length = 60, unique = true)
    private String username;               // 账号密码登录账号（唯一，未设置则为 NULL）

    @JsonIgnore                            // 密码哈希绝不出现在任何接口响应中
    @Column(name = "password_hash", length = 60)
    private String passwordHash;           // BCrypt 哈希；未设置则为 NULL

    @Column(name = "is_mock")
    private Boolean isMock = false;

    // 校园身份
    @Column(name = "henau_openid", length = 64)
    private String henauOpenid;

    @Column(name = "real_name", length = 60)
    private String realName;

    @Column(name = "student_id", length = 40)
    private String studentId;

    @Column(length = 60)
    private String college;

    @Column(name = "verified_school")
    private Boolean verifiedSchool = false;

    @Column(name = "school_status", length = 20)
    private String schoolStatus = "";

    // 教师认证
    @Column(name = "teacher_certified")
    private Boolean teacherCertified = false;

    @Column(name = "teacher_pending")
    private Boolean teacherPending = false;

    // 治理 / 封禁
    @Column(name = "banned")
    private Boolean banned = false;

    @Column(name = "banned_reason", length = 255)
    private String bannedReason;

    @Column(name = "banned_at")
    private LocalDateTime bannedAt;

    @Column(name = "banned_by", length = 64)
    private String bannedBy;

    @Column(name = "unbanned_at")
    private LocalDateTime unbannedAt;

    @Column(name = "unbanned_by", length = 64)
    private String unbannedBy;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
