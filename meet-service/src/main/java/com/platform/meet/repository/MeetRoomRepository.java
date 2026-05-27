package com.platform.meet.repository;

import com.platform.meet.domain.MeetRoom;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MeetRoomRepository extends JpaRepository<MeetRoom, UUID> {

    List<MeetRoom> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);
    List<MeetRoom> findAllByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, String Status);
}
