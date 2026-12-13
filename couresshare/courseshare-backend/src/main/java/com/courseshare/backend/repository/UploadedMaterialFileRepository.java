package com.courseshare.backend.repository;

import com.courseshare.backend.entity.UploadedMaterialFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UploadedMaterialFileRepository extends JpaRepository<UploadedMaterialFile, String> {
}
