package com.platform.payment.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "tenant_payment_config", schema = "payment")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class TenantPaymentConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, unique = true)
    private UUID tenantId;

    @Column(name = "gateway_type", nullable = false)
    private String gatewayType;

    @Column(name = "public_key")
    private String publicKey;

    @Column(name = "secret_key", nullable = false)
    private String secretKey;

    @Column(name = "webhook_secret")
    private String webhookSecret;

    @Column(nullable = false)
    private String mode;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = OffsetDateTime.now();
        active = true;
        if (mode == null) mode = "sandbox";
        if (gatewayType == null) gatewayType = "STRIPE";
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }
}
