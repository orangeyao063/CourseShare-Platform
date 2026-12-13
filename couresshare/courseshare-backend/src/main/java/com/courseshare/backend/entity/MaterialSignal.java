package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "material_signals")
public class MaterialSignal {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "material_id", length = 64, nullable = false)
    private String materialId;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
