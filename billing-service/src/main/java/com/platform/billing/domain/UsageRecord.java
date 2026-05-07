package com.platform.billing.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "usage_records", schema = "billing")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class UsageRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(nullable = false)
    private String metric;

    @Column(nullable = false)
    private Long quantity;

    @Column(name = "period", nullable = false)
    private String billingPeriod;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private OffsetDateTime recordedAt;

    @PrePersist
    void onCreate() {
        recordedAt = OffsetDateTime.now();
    }

}
