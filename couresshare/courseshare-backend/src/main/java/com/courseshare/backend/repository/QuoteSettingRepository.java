package com.courseshare.backend.repository;

import com.courseshare.backend.entity.QuoteSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuoteSettingRepository extends JpaRepository<QuoteSetting, Integer> {
}
