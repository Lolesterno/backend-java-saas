package com.platform.meet.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.web.socket.WebSocketSession;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RoomStateServiceTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOps;

    /** Redis en memoria: claves escritas con set() y consultadas con hasKey(). */
    private final Set<String> redisKeys = new HashSet<>();
    private RoomStateService state;

    @BeforeEach
    void setUp() {
        state = new RoomStateService(redisTemplate, new ObjectMapper());
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        doAnswer(inv -> redisKeys.add(inv.getArgument(0)))
                .when(valueOps).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
        when(redisTemplate.hasKey(anyString())).thenAnswer(inv -> redisKeys.contains(inv.<String>getArgument(0)));
        when(redisTemplate.delete(anyString())).thenAnswer(inv -> redisKeys.remove(inv.<String>getArgument(0)));
    }

    private WebSocketSession session(String id) {
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.getId()).thenReturn(id);
        return s;
    }

    @Test
    void registerSession_storesNameAndTenant() {
        WebSocketSession s = session("s1");

        state.registerSession(s, "Ana", "tenant-1");

        assertThat(state.getSession("s1")).isSameAs(s);
        assertThat(state.getSessionName("s1")).isEqualTo("Ana");
        assertThat(state.getSessionTenant("s1")).isEqualTo("tenant-1");
        assertThat(state.getSessionName("unknown")).isEqualTo("Anonimo");
    }

    @Test
    void createRoom_registersHostWithTwoHourTtl() {
        state.createRoom("room-1", "host-session");

        assertThat(state.isHost("room-1", "host-session")).isTrue();
        assertThat(state.isHost("room-1", "other")).isFalse();
        assertThat(state.getHostSession("room-1")).isEqualTo("host-session");
        verify(valueOps).set(startsWith("meet:room"), eq("host-session"), eq(2L), eq(TimeUnit.HOURS));
    }

    @Test
    void joinAndLeaveRoom() {
        state.registerSession(session("s1"), "Ana", "t");
        state.registerSession(session("s2"), "Luis", "t");
        state.createRoom("room-1", "s1");

        state.joinRoom("room-1", "s1");
        state.joinRoom("room-1", "s2");
        assertThat(state.getRoomSessions("room-1")).containsExactlyInAnyOrder("s1", "s2");
        assertThat(state.getRoomParticipants("room-1"))
                .containsExactlyInAnyOrder(Map.of("sessionId", "s1", "name", "Ana"), Map.of("sessionId", "s2", "name", "Luis"));

        state.leaveRoom("room-1", "s2");
        assertThat(state.getRoomSessions("room-1")).containsExactly("s1");
    }

    @Test
    void unknownRoom_hasNoSessions() {
        assertThat(state.getRoomSessions("nope")).isEmpty();
        assertThat(state.getRoomParticipants("nope")).isEmpty();
    }

    @Test
    void waitingRoom() {
        state.createRoom("room-1", "host");

        state.addToWaiting("room-1", "guest");
        assertThat(state.isWaiting("room-1", "guest")).isTrue();

        state.removeFromWaiting("room-1", "guest");
        assertThat(state.isWaiting("room-1", "guest")).isFalse();
        assertThat(state.isWaiting("other-room", "guest")).isFalse();
    }

    @Test
    void removeSession_cleansEverything() {
        state.registerSession(session("s1"), "Ana", "t");
        state.createRoom("room-1", "s1");
        state.joinRoom("room-1", "s1");

        state.removeSession("s1");

        assertThat(state.getSession("s1")).isNull();
        assertThat(state.getSessionTenant("s1")).isNull();
        assertThat(state.getRoomSessions("room-1")).isEmpty();
    }

    @Test
    void closeRoom_removesRoomState() {
        state.createRoom("room-1", "host");
        state.joinRoom("room-1", "host");

        state.closeRoom("room-1");

        assertThat(state.getRoomSessions("room-1")).isEmpty();
        assertThat(state.getHostSession("room-1")).isNull();
        verify(redisTemplate).delete("meet:room:room-1");
    }

    @Test
    @DisplayName("BUG-MEET-01 corregido: una sala creada existe para los invitados")
    void createdRoom_exists() {
        state.createRoom("room-1", "host");

        assertThat(state.roomExists("room-1")).isTrue();
        verify(valueOps).set(eq("meet:room:room-1"), eq("host"), eq(2L), eq(TimeUnit.HOURS));

        state.closeRoom("room-1");
        assertThat(state.roomExists("room-1")).isFalse();
    }

    @Test
    @DisplayName("BUG-MEET-03: removeSession no falla si la sala no tiene sala de espera")
    void removeSession_withoutWaitingRoom_doesNotThrow() {
        state.registerSession(session("s1"), "Ana", "t");
        state.joinRoom("room-without-waiting", "s1");

        assertThatCode(() -> state.removeSession("s1")).doesNotThrowAnyException();
    }
}
