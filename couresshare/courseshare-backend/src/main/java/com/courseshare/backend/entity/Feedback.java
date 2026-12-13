package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "feedbacks")
public class Feedback {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_openid", length = 64)
    private String userOpenid = "";

    @Column(name = "user_name", length = 60)
    private String userName = "";

    @Column(length = 20)
    private String type = "建议";   // 建议 / 问题 / 其他

    @Column(length = 1000, nullable = false)
    private String content;

    @Column(length = 100)
    private String contact = "";

    @Column(length = 20)
    private String status = "new";   // new / handled / ignored

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
