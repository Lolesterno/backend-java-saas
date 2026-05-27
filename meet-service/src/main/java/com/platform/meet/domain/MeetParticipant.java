package com.platform.meet.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "meet_participants")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class MeetParticipant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "room_id", nullable = false)
    private UUID roomId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String role;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private OffsetDateTime joinedAt;

    @Column(name = "left_at")
    private OffsetDateTime leftAt;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @PrePersist
    void onCreate() {
        joinedAt = OffsetDateTime.now();
        if (role == null) role = "PARTICIPANT";
    }
}
