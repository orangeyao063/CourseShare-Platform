package com.courseshare.backend.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "courses")
public class Course {
    @Id
    @Column(name = "id", length = 64)
    private String id;

    @Column(nullable = false, length = 40)
    private String name;

    @Column(length = 20)
    private String teacher = "";

    @Column(length = 60)
    private String dept = "";

    @Column(length = 40)
    private String semester = "";

    @Column(nullable = false, precision = 12, scale = 2)
    @PositiveOrZero(message = "学分不能为负数")
    @Digits(integer = 10, fraction = 2, message = "学分最多保留两位小数")
    private BigDecimal credits = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Board board = Board.course;

    @Column(length = 10)
    private String subject = "";

    @Column(name = "cover_theme", length = 20)
    private String coverTheme = "";

    @Column(name = "cover_image", length = 255)
    private String coverImage = "";

    @Column(name = "cover_label", length = 4)
    private String coverLabel = "";

    @Column(length = 200)
    private String description = "";

    @Column(columnDefinition = "json")
    private String tags;            // JSON 数组，存为文本

    @Column(name = "material_count")
    private Integer materialCount = 0;

    private Integer downloads = 0;

    @Column(name = "has_materials")
    private Boolean hasMaterials = false;

    @Column(name = "teacher_guide", length = 500)
    private String teacherGuide = "";

    @Column(name = "creator_openid", length = 64)
    private String creatorOpenid = "";

    @Column(name = "creator_name", length = 60)
    private String creatorName = "";

    private String source = "user";

    private String status = "active";

    @Column(name = "claim_status", length = 20)
    private String claimStatus = "unclaimed";

    @Column(name = "claimed_by", length = 64)
    private String claimedBy;

    @Column(name = "creation_request_id", length = 128)
    private String creationRequestId;

    @Column(name = "creation_fingerprint", length = 64)
    private String creationFingerprint;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    // 讨论数：由 discussions 表实时统计，不落库（@Transient）
    @Transient
    private Integer discussionCount = 0;

    public enum Board { course, kaoyan, kaogong }
}
