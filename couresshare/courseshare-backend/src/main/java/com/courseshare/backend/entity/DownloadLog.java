package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "download_logs")
public class DownloadLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "material_id", length = 64, nullable = false)
    private String materialId;

    @Column(length = 64, nullable = false)
    private String openid;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
