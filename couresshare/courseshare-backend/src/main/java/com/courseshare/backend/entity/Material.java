package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "materials")
public class Material {
    @Id
    @Column(name = "id", length = 64)
    private String id;

    @Column(name = "course_id", length = 64, nullable = false)
    private String courseId;

    @Column(length = 120)
    private String title = "";

    @Column(name = "file_name", length = 255)
    private String fileName = "";

    @Column(name = "file_url", length = 512)
    private String fileUrl = "";

    @Column(name = "file_size", length = 20)
    private String fileSize = "";

    @Column(name = "file_size_bytes")
    private Long fileSizeBytes = 0L;

    @Column(name = "storage_mode", length = 20)
    private String storageMode = "cloud";

    @Column(name = "uploader_openid", length = 64)
    private String uploaderOpenid = "";

    @Column(name = "uploader_name", length = 60)
    private String uploaderName = "";

    private Integer downloads = 0;

    private Boolean recommended = false;

    private String status = "active";

    /**
     * AI 知识库索引状态：PENDING / INDEXING / SUCCESS / FAILED / SKIPPED。
     * 改造前上传的资料为 null（那时没有这个状态），前端按「未知」处理。
     */
    @Column(name = "index_status", length = 16)
    private String indexStatus;

    /**
     * 索引失败 / 跳过的原因，成功时为空
     */
    @Column(name = "index_error", length = 500)
    private String indexError;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "agent_doc_id", length = 20)
    private String agentDocId;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
