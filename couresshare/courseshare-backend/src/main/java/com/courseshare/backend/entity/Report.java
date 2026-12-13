package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "reports")
public class Report {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reporter_openid", length = 64, nullable = false)
    private String reporterOpenid;

    @Column(name = "target_type", length = 20)
    private String targetType = "";

    @Column(name = "target_id", length = 64)
    private String targetId = "";

    @Column(name = "target_title", length = 255)
    private String targetTitle = "";

    @Column(name = "report_type", length = 20)
    private String reportType;

    @Column(length = 255)
    private String reason;

    @Column(length = 20)
    private String status = "pending";      // pending / handled / ignored

    private Boolean handled = false;

    @Column(length = 64)
    private String handler;

    @Column(name = "handled_at")
    private LocalDateTime handledAt;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
