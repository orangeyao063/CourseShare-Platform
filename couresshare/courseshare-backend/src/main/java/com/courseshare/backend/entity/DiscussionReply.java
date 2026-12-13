package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "discussion_replies")
public class DiscussionReply {
    @Id
    @Column(name = "id", length = 64)
    private String id;

    @Column(name = "post_id", length = 64, nullable = false)
    private String postId;

    @Column(name = "course_id", length = 64, nullable = false)
    private String courseId;

    @Column(length = 500, nullable = false)
    private String body;

    @Column(name = "author_id", length = 64, nullable = false)
    private String authorId;

    @Column(name = "author_name", length = 60)
    private String authorName = "";

    @Column(name = "parent_reply_id", length = 64)
    private String parentReplyId;

    @Column(name = "parent_author_name", length = 60)
    private String parentAuthorName;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "creation_request_id", length = 128)
    private String creationRequestId;

    @Column(name = "creation_fingerprint", length = 64)
    private String creationFingerprint;
}
