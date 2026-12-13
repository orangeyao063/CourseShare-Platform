package com.courseshare.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

@Data
@Entity
@Table(name = "uploaded_material_files")
public class UploadedMaterialFile {

    @Id
    @Column(length = 100)
    private String url;

    @Column(nullable = false, length = 64)
    private String owner;

    @Column(nullable = false, length = 255)
    private String fileName;

    @Column(nullable = false)
    private long size;
}
