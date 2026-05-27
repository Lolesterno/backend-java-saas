package com.platform.meet.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "meet_rooms")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class MeetRoom {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(nullable = false)
    private String name;

    @Column(name = "host_id", nullable = false)
    private UUID hostId;

    @Column(name = "host_name")
    private String hostName;

    @Column(nullable = false)
    private String status;

    @Column(name = "started_at", nullable = false, updatable = false)
    private OffsetDateTime startedAt;

    @Column(name = "ended_at")
    private OffsetDateTime endedAt;

    @Column(name = "participant_count")
    private Integer participantCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = startedAt = OffsetDateTime.now();
        if (status == null) status = "ACTIVE";
        if (participantCount == null) participantCount = 0;
    }

}
