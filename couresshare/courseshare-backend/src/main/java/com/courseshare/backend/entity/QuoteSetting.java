package com.courseshare.backend.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "quote_settings")
public class QuoteSetting {
    @Id
    @Column(name = "id")
    private Integer id = 1;

    private Boolean enabled = true;

    @Column(name = "interval_seconds")
    private Integer intervalSeconds = 15;

    @Column(name = "anchor_at")
    private LocalDateTime anchorAt;

    private Integer version = 0;
}
