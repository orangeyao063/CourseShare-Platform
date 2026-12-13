package com.courseshare.backend.repository;

import com.courseshare.backend.entity.OauthStateRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** 授权 state 记录仓储（一次性校验 + 防重放）。 */
public interface OauthStateRecordRepository extends JpaRepository<OauthStateRecord, String> {

    /**
     * 原子消费 state：只有 consumed=false 时才会更新成功。
     * 返回 0 表示已被使用过（并发回调 / 重放），调用方应直接拒绝。
     */
    @Transactional
    @Modifying
    @Query("update OauthStateRecord s set s.consumed = true, s.consumedAt = :now "
            + "where s.stateId = :id and s.consumed = false")
    int markConsumed(@Param("id") String id, @Param("now") LocalDateTime now);
}
