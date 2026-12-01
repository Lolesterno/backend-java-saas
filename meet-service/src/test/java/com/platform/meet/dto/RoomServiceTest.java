package com.platform.meet.dto;

import com.platform.meet.domain.MeetChatMessage;
import com.platform.meet.domain.MeetParticipant;
import com.platform.meet.domain.MeetRoom;
import com.platform.meet.repository.MeetChatRepository;
import com.platform.meet.repository.MeetParticipantRepository;
import com.platform.meet.repository.MeetRoomRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomServiceTest {

    @Mock MeetRoomRepository roomRepository;
    @Mock MeetParticipantRepository participantRepository;
    @Mock MeetChatRepository chatRepository;
    @Mock JdbcTemplate jdbcTemplate;
    @InjectMocks RoomService roomService;

    private final String tenantId = "123e4567-e89b-12d3-a456-426614174000";
    private final String searchPath = "SET search_path TO tenant_123e4567_e89b_12d3_a456_426614174000, public";
    private final UUID roomId = UUID.randomUUID();

    @Test
    void createRoom_switchesSchemaAndRegistersHost() {
        UUID hostId = UUID.randomUUID();
        when(roomRepository.save(any(MeetRoom.class))).thenAnswer(inv -> {
            MeetRoom r = inv.getArgument(0);
            r.setId(roomId);
            r.setStatus("ACTIVE");
            return r;
        });

        RoomResponse response = roomService.createRoom(new CreateRoomRequest("Entrega vehículo", "Ana"), tenantId, hostId);

        verify(jdbcTemplate).execute(searchPath);
        assertThat(response.id()).isEqualTo(roomId);
        assertThat(response.name()).isEqualTo("Entrega vehículo");
        assertThat(response.hostname()).isEqualTo("Ana");

        ArgumentCaptor<MeetParticipant> host = ArgumentCaptor.forClass(MeetParticipant.class);
        verify(participantRepository).save(host.capture());
        assertThat(host.getValue().getRole()).isEqualTo("HOST");
        assertThat(host.getValue().getUserId()).isEqualTo(hostId);
        assertThat(host.getValue().getRoomId()).isEqualTo(roomId);
    }

    @Test
    void createRoom_withoutHostname_namesHostHost() {
        roomService.createRoom(new CreateRoomRequest("Sala", null), tenantId, UUID.randomUUID());

        ArgumentCaptor<MeetParticipant> host = ArgumentCaptor.forClass(MeetParticipant.class);
        verify(participantRepository).save(host.capture());
        assertThat(host.getValue().getName()).isEqualTo("Host");
    }

    @Test
    void addParticipant_incrementsCount() {
        MeetRoom room = MeetRoom.builder().id(roomId).participantCount(1).build();
        when(roomRepository.findById(roomId)).thenReturn(Optional.of(room));

        roomService.addParticipant(roomId, tenantId, "Luis");

        assertThat(room.getParticipantCount()).isEqualTo(2);
        ArgumentCaptor<MeetParticipant> p = ArgumentCaptor.forClass(MeetParticipant.class);
        verify(participantRepository).save(p.capture());
        assertThat(p.getValue().getRole()).isEqualTo("PARTICIPANT");
        assertThat(p.getValue().getName()).isEqualTo("Luis");
    }

    @Test
    void removeParticipant_recordsLeftAtAndDuration() {
        MeetParticipant p = MeetParticipant.builder().roomId(roomId).name("Luis")
                .joinedAt(OffsetDateTime.now().minusMinutes(5)).build();
        when(participantRepository.findByRoomIdAndName(roomId, "Luis")).thenReturn(Optional.of(p));

        roomService.removeParticipant(roomId, tenantId, "Luis");

        assertThat(p.getLeftAt()).isNotNull();
        assertThat(p.getDurationSeconds()).isBetween(299, 301);
    }

    @Test
    void saveMessage() {
        roomService.saveMessage(roomId, tenantId, "Ana", "Hola");

        ArgumentCaptor<MeetChatMessage> captor = ArgumentCaptor.forClass(MeetChatMessage.class);
        verify(chatRepository).save(captor.capture());
        assertThat(captor.getValue().getSenderName()).isEqualTo("Ana");
        assertThat(captor.getValue().getMessage()).isEqualTo("Hola");
        assertThat(captor.getValue().getTenantId()).isEqualTo(UUID.fromString(tenantId));
    }

    @Test
    void closeRoom_marksClosed() {
        MeetRoom room = MeetRoom.builder().id(roomId).status("ACTIVE").build();
        when(roomRepository.findById(roomId)).thenReturn(Optional.of(room));

        roomService.closeRoom(roomId, tenantId);

        assertThat(room.getStatus()).isEqualTo("CLOSED");
        assertThat(room.getEndedAt()).isNotNull();
    }

    @Test
    void queries_useTenantSchema() {
        when(roomRepository.findAllByTenantIdOrderByCreatedAtDesc(UUID.fromString(tenantId)))
                .thenReturn(List.of(MeetRoom.builder().id(roomId).name("Sala").build()));
        when(chatRepository.findAllByRoomIdOrderBySentAtAsc(roomId))
                .thenReturn(List.of(MeetChatMessage.builder().senderName("Ana").message("Hola").build()));
        when(participantRepository.findAllByRoomId(roomId))
                .thenReturn(List.of(MeetParticipant.builder().name("Ana").role("HOST").build()));

        assertThat(roomService.listRooms(tenantId)).extracting(RoomResponse::name).containsExactly("Sala");
        assertThat(roomService.getChatHistory(roomId, tenantId)).extracting(ChatMessageResponse::message).containsExactly("Hola");
        assertThat(roomService.getParticipants(roomId, tenantId)).extracting(ParticipantResponse::role).containsExactly("HOST");
        verify(jdbcTemplate, times(3)).execute(searchPath);
    }
}
