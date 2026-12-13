package com.courseshare.backend.repository;

import com.courseshare.backend.entity.Admin;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminRepository extends JpaRepository<Admin, Long> {
    Admin findByUsername(String username);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from Admin a where lower(a.role) = 'super' order by a.id")
    java.util.List<Admin> findSuperAdminsForUpdate();
}
