package com.courseshare.backend.repository;

import com.courseshare.backend.entity.OauthLoginTicket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** 一次性登录票据仓储。 */
public interface OauthLoginTicketRepository extends JpaRepository<OauthLoginTicket, String> {

    /** 原子消费票据：返回 0 表示已用过（防重放）。 */
    @Transactional
    @Modifying
    @Query("update OauthLoginTicket t set t.consumed = true, t.consumedAt = :now "
            + "where t.ticket = :ticket and t.consumed = false")
    int markConsumed(@Param("ticket") String ticket, @Param("now") LocalDateTime now);
}
