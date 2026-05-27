package com.platform.meet.repository;

import com.platform.meet.domain.MeetChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MeetChatRepository extends JpaRepository<MeetChatMessage, UUID> {
    List<MeetChatMessage> findAllByRoomIdOrderBySentAtAsc(UUID roomId);
}
