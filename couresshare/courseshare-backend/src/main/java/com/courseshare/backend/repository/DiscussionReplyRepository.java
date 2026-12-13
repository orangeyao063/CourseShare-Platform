package com.courseshare.backend.repository;

import com.courseshare.backend.entity.DiscussionReply;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiscussionReplyRepository extends JpaRepository<DiscussionReply, String> {
    java.util.List<DiscussionReply> findByPostIdOrderByCreatedAtAscIdAsc(String postId);
}
