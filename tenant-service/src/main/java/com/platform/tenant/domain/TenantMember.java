package com.platform.tenant.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "tenant_members")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class TenantMember {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String role;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "invited_at", nullable = false, updatable = false)
    private OffsetDateTime invitedAt;

    @Column(name = "joined_at")
    private OffsetDateTime joinedAt;

    @PrePersist
    void onCreate() {
        invitedAt = OffsetDateTime.now();
        if (role == null) role = "MEMBER";
        active = true;
    }

}
