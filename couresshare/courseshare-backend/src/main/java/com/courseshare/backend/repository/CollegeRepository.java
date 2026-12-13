package com.courseshare.backend.repository;

import com.courseshare.backend.entity.College;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CollegeRepository extends JpaRepository<College, Long> {
    boolean existsByName(String name);
}
