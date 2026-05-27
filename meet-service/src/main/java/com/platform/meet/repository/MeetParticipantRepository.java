package com.platform.meet.repository;

import com.platform.meet.domain.MeetParticipant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MeetParticipantRepository extends JpaRepository<MeetParticipant, UUID> {
    List<MeetParticipant> findAllByRoomId(UUID roomId);
    Optional<MeetParticipant> findByRoomIdAndName(UUID roomId, String name);
}
