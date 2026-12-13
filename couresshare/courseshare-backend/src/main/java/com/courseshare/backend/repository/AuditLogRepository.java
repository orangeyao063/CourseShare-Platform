package com.courseshare.backend.repository;

import com.courseshare.backend.entity.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

/** 审计日志仓储。 */
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
}
