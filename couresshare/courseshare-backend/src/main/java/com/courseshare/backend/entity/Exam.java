package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "exams")
public class Exam {
    @Id
    @Column(name = "id", length = 64)
    private String id;

    @Column(length = 64, nullable = false)
    private String openid;

    @Column(name = "course_id", length = 64)
    private String courseId;

    @Column(length = 120)
    private String title = "";

    @Column(name = "exam_type", length = 20)
    private String examType = "practice";

    @Column(columnDefinition = "json")
    private String content;       // 题目与作答（推断字段）

    private Integer score;

    @Column(name = "created_at")
    private LocalDateTime createdAt;
}
