package com.platform.meet.dto;

import com.platform.meet.config.TenantContext;
import com.platform.meet.domain.MeetChatMessage;
import com.platform.meet.domain.MeetParticipant;
import com.platform.meet.domain.MeetRoom;
import com.platform.meet.repository.MeetChatRepository;
import com.platform.meet.repository.MeetParticipantRepository;
import com.platform.meet.repository.MeetRoomRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoomService {

    private final MeetRoomRepository roomRepository;
    private final MeetParticipantRepository participantRepository;
    private final MeetChatRepository chatRepository;
    private final JdbcTemplate jdbcTemplate;

    @Transactional
    public RoomResponse createRoom(CreateRoomRequest request, String tenantId, UUID hostId) {
        jdbcTemplate.execute("SET search_path TO " + TenantContext.buildSchema(tenantId) + ", public");

        MeetRoom room = MeetRoom.builder()
                .tenantId(UUID.fromString(tenantId))
                .name(request.name())
                .hostId(hostId)
                .hostName(request.hostname())
                .build();
        roomRepository.save(room);

        MeetParticipant host = MeetParticipant.builder()
                .roomId(room.getId())
                .tenantId(UUID.fromString(tenantId))
                .userId(hostId)
                .name(request.hostname() != null ? request.hostname() : "Host")
                .role("HOST")
                .build();

        participantRepository.save(host);

        log.info("Room created: {} - Tenant: {}", room.getId(), tenantId);
        return toResponse(room);
    }

    @Transactional
    public void addParticipant(UUID roomId, String tenantId, String name) {
        jdbcTemplate.execute("SET search_path TO " + TenantContext.buildSchema(tenantId) + ", public");

        MeetParticipant participant = MeetParticipant.builder()
                .roomId(roomId)
                .tenantId(UUID.fromString(tenantId))
                .name(name)
                .role("PARTICIPANT")
                .build();

        participantRepository.save(participant);

        roomRepository.findById(roomId).ifPresent(room -> {
            room.setParticipantCount(room.getParticipantCount() + 1);
            roomRepository.save(room);
        });
    }

    @Transactional
    public void removeParticipant(UUID roomId, String tenantId, String name) {
        jdbcTemplate.execute("SET search_path TO " + TenantContext.buildSchema(tenantId) + ", public");

        participantRepository.findByRoomIdAndName(roomId, name).ifPresent(p -> {
            p.setLeftAt(OffsetDateTime.now());
            if (p.getJoinedAt() != null) {
               p.setDurationSeconds((int) ChronoUnit.SECONDS.between(p.getJoinedAt(), p.getLeftAt()));
            }
            participantRepository.save(p);
        });
    }

    @Transactional
    public void saveMessage(UUID roomId, String tenantId, String senderName, String message) {
        jdbcTemplate.execute("SET search_path TO " + TenantContext.buildSchema(tenantId) + ", public");

        MeetChatMessage chat = MeetChatMessage.builder()
                .roomId(roomId)
                .tenantId(UUID.fromString(tenantId))
                .senderName(senderName)
                .message(message)
                .build();

        chatRepository.save(chat);
    }

    @Transactional
    public void closeRoom(UUID roomId, String tenantId) {
        jdbcTemplate.execute("SET search_path TO " + TenantContext.buildSchema(tenantId) + ", public");
        roomRepository.findById(roomId).ifPresent(room -> {
            room.setStatus("CLOSED");
            room.setEndedAt(OffsetDateTime.now());
            roomRepository.save(room);
        });
    }

    public List<RoomResponse> listRooms(String tenantId) {
        jdbcTemplate.execute("SET search_path TO " + TenantContext.buildSchema(tenantId) + ", public");
        return roomRepository.findAllByTenantIdOrderByCreatedAtDesc(UUID.fromString(tenantId))
                .stream().map(this::toResponse).toList();
    }

    public List<ChatMessageResponse> getChatHistory(UUID roomId, String tenantId) {
        jdbcTemplate.execute("SET search_path TO " + TenantContext.buildSchema(tenantId) + ", public");

        return chatRepository.findAllByRoomIdOrderBySentAtAsc(roomId)
                .stream().map(m -> new ChatMessageResponse(
                        m.getId(), m.getSenderName(), m.getMessage(), m.getSentAt()
                )).toList();
    }

    public List<ParticipantResponse> getParticipants(UUID roomId, String tenantId) {
        jdbcTemplate.execute("SET search_path TO " + TenantContext.buildSchema(tenantId) + ", public");

        return participantRepository.findAllByRoomId(roomId)
                .stream().map(p -> new ParticipantResponse(
                        p.getId(), p.getName(), p.getRole(),
                        p.getJoinedAt(), p.getLeftAt(), p.getDurationSeconds()
                )).toList();
    }

    private RoomResponse toResponse(MeetRoom r) {
        return new RoomResponse(r.getId(), r.getName(), r.getHostName(), r.getStatus(),
                r.getStartedAt(), r.getEndedAt(), r.getParticipantCount());
    }

}
