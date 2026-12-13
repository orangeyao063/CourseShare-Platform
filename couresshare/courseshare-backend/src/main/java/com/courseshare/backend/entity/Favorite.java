package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "favorites")
public class Favorite {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 64, nullable = false)
    private String openid;

    @Column(name = "target_type", length = 20)
    private String targetType = "course";

    @Column(name = "target_id", length = 64, nullable = false)
    private String targetId;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
