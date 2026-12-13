package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "discussions")
public class Discussion {
    @Id
    @Column(name = "id", length = 64)
    private String id;

    @Column(name = "course_id", length = 64, nullable = false)
    private String courseId;

    @Column(length = 50, nullable = false)
    private String title;

    @Column(length = 2000, nullable = false)
    private String body;

    @Column(name = "author_id", length = 64, nullable = false)
    private String authorId;

    @Column(name = "author_name", length = 60)
    private String authorName = "";

    // 数据库列是 ENUM('course-content','exam-prep','resource')，Java 枚举只能用下划线，
    // 因此必须经 converter 转换；不能用 @Enumerated(STRING)，否则写入报 Data truncated（500）。
    @Convert(converter = DiscussionTagConverter.class)
    @Column(length = 20)
    private Tag tag = Tag.course_content;

    @Column(name = "reply_count")
    private Integer replyCount = 0;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "creation_request_id", length = 128)
    private String creationRequestId;

    @Column(name = "creation_fingerprint", length = 64)
    private String creationFingerprint;

    public enum Tag {
        course_content, exam_prep, resource;

        /**
         * 兼容前端传来的连字符写法（course-content / exam-prep）以及大小写差异。
         * 不加这个，Jackson 反序列化会直接失败，导致发帖返回 500/400。
         */
        @com.fasterxml.jackson.annotation.JsonCreator
        public static Tag fromValue(String value) {
            if (value == null || value.isBlank()) {
                return course_content;
            }
            String normalized = value.trim().toLowerCase().replace('-', '_');
            for (Tag tag : values()) {
                if (tag.name().equals(normalized)) {
                    return tag;
                }
            }
            return course_content;
        }
    }
}
