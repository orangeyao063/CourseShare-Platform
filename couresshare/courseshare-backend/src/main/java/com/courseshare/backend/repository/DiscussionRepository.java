package com.courseshare.backend.repository;

import com.courseshare.backend.entity.Discussion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface DiscussionRepository extends JpaRepository<Discussion, String> {

    List<Discussion> findByCourseId(String courseId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Discussion d where d.id = :id")
    java.util.Optional<Discussion> findForReplyUpdate(@org.springframework.data.repository.query.Param("id") String id);

    // 按课程分组统计讨论数，供课程列表/详情的 discussionCount 使用
    @Query("select d.courseId, count(d) from Discussion d group by d.courseId")
    List<Object[]> countByCourseIdGrouped();
}
