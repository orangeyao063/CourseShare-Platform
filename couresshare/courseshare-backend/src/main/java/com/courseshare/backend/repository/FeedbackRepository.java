package com.courseshare.backend.repository;

import com.courseshare.backend.entity.Feedback;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FeedbackRepository extends JpaRepository<Feedback, Long> {
    /** 管理端列表：最新提交的排在前面（同一秒内按自增 id 兜底排序）。 */
    List<Feedback> findAllByOrderByCreatedAtDescIdDesc();
}
