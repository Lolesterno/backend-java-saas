package com.platform.meet.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.meet.dto.RoomService;
import com.platform.meet.service.RoomStateService;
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
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Señalización WebRTC con estado real (RoomStateService) y sesiones WebSocket simuladas
 * que registran los mensajes recibidos.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SignalingHandlerTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOps;
    @Mock RoomService roomService;

    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<String, List<JsonNode>> inbox = new HashMap<>();
    private RoomStateService state;
    private SignalingHandler handler;

    private final String roomId = UUID.randomUUID().toString();
    private final String tenantId = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(redisTemplate.hasKey(anyString())).thenReturn(false);
        state = new RoomStateService(redisTemplate, mapper);
        handler = new SignalingHandler(state, roomService, mapper);
    }

    private WebSocketSession session(String id) throws Exception {
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.getId()).thenReturn(id);
        when(s.isOpen()).thenReturn(true);
        inbox.put(id, new ArrayList<>());
        doAnswer(inv -> {
            TextMessage m = inv.getArgument(0);
            inbox.get(id).add(mapper.readTree(m.getPayload()));
            return null;
        }).when(s).sendMessage(any(TextMessage.class));
        return s;
    }

    private void send(WebSocketSession from, String json) throws Exception {
        handler.handleTextMessage(from, new TextMessage(json));
    }

    private JsonNode last(String sessionId) {
        List<JsonNode> msgs = inbox.get(sessionId);
        assertThat(msgs).as("mensajes recibidos por " + sessionId).isNotEmpty();
        return msgs.get(msgs.size() - 1);
    }

    /** Sala con host "host" y participante "guest" ya admitidos. */
    private void roomWithHostAndGuest(WebSocketSession host, WebSocketSession guest) {
        state.registerSession(host, "Host", tenantId);
        state.registerSession(guest, "Guest", tenantId);
        state.createRoom(roomId, "host");
        state.joinRoom(roomId, "host");
        state.joinRoom(roomId, "guest");
    }

    @Test
    void hostJoiningNewRoom_createsItAndReceivesRoomState() throws Exception {
        WebSocketSession host = session("host");

        send(host, """
                {"type":"JOIN_ROOM","roomId":"%s","senderName":"Ana","tenantId":"%s","payload":{"isHost":true}}
                """.formatted(roomId, tenantId));

        JsonNode msg = last("host");
        assertThat(msg.get("type").asText()).isEqualTo("ROOM_STATE");
        assertThat(msg.at("/payload/role").asText()).isEqualTo("host");
        assertThat(msg.at("/payload/participants/0/name").asText()).isEqualTo("Ana");
        assertThat(state.isHost(roomId, "host")).isTrue();
        assertThat(state.getSessionTenant("host")).isEqualTo(tenantId);
    }

    @Test
    void guestJoiningUnknownRoom_receivesError() throws Exception {
        WebSocketSession guest = session("guest");

        send(guest, """
                {"type":"JOIN_ROOM","roomId":"%s","senderName":"Luis","tenantId":"%s"}
                """.formatted(roomId, tenantId));

        assertThat(last("guest").get("type").asText()).isEqualTo("ERROR");
        assertThat(last("guest").get("message").asText()).isEqualTo("Room not found");
    }

    @Test
    void joinWithoutName_usesAnonimo() throws Exception {
        WebSocketSession host = session("host");

        send(host, "{\"type\":\"JOIN_ROOM\",\"roomId\":\"" + roomId + "\",\"tenantId\":\"" + tenantId
                + "\",\"payload\":{\"isHost\":true}}");

        assertThat(state.getSessionName("host")).isEqualTo("Anonimo");
    }

    @Test
    @DisplayName("BUG-MEET-06: JOIN_ROOM sin tenantId responde ERROR")
    void joinWithoutTenant_returnsError() throws Exception {
        WebSocketSession host = session("host");

        assertThatCode(() -> send(host, "{\"type\":\"JOIN_ROOM\",\"roomId\":\"" + roomId + "\",\"payload\":{\"isHost\":true}}"))
                .doesNotThrowAnyException();
        assertThat(last("host").get("type").asText()).isEqualTo("ERROR");
        assertThat(state.getSessionName("host")).isEqualTo("Anonimo"); // no se registró la sesión
    }

    @Test
    @DisplayName("BUG-MEET-02 corregido: el invitado espera y el host recibe KNOCK")
    void guestJoiningExistingRoom_waitsAndHostIsKnocked() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");
        state.registerSession(host, "Host", tenantId);
        state.createRoom(roomId, "host");
        state.joinRoom(roomId, "host");
        when(redisTemplate.hasKey("meet:room:" + roomId)).thenReturn(true);

        send(guest, """
                {"type":"JOIN_ROOM","roomId":"%s","senderName":"Luis","tenantId":"%s"}
                """.formatted(roomId, tenantId));

        assertThat(last("guest").get("type").asText()).isEqualTo("WAITING");
        assertThat(last("host").get("type").asText()).isEqualTo("KNOCK");
        assertThat(state.isWaiting(roomId, "guest")).isTrue();
    }

    @Test
    @DisplayName("Flujo completo: host crea sala, invitado llama a la puerta, host lo admite")
    void fullJoinKnockAdmitFlow() throws Exception {
        java.util.Set<String> redisKeys = new java.util.HashSet<>();
        doAnswer(inv -> redisKeys.add(inv.getArgument(0)))
                .when(valueOps).set(anyString(), anyString(), anyLong(), any(java.util.concurrent.TimeUnit.class));
        when(redisTemplate.hasKey(anyString())).thenAnswer(inv -> redisKeys.contains(inv.<String>getArgument(0)));
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");

        send(host, """
                {"type":"JOIN_ROOM","roomId":"%s","senderName":"Ana","tenantId":"%s","payload":{"isHost":true}}
                """.formatted(roomId, tenantId));
        send(guest, """
                {"type":"JOIN_ROOM","roomId":"%s","senderName":"Luis","tenantId":"%s"}
                """.formatted(roomId, tenantId));

        assertThat(last("guest").get("type").asText()).isEqualTo("WAITING");
        assertThat(last("host").get("type").asText()).isEqualTo("KNOCK");
        assertThat(last("host").get("senderId").asText()).isEqualTo("guest");

        send(host, "{\"type\":\"ADMIT\",\"roomId\":\"" + roomId + "\",\"targetId\":\"guest\"}");

        assertThat(last("guest").get("type").asText()).isEqualTo("ADMIT");
        assertThat(last("host").get("type").asText()).isEqualTo("PARTICIPANT_JOINED");
        assertThat(state.getRoomSessions(roomId)).containsExactlyInAnyOrder("host", "guest");
        verify(roomService).addParticipant(UUID.fromString(roomId), tenantId, "Luis");
    }

    @Test
    void claimingHostOnExistingRoom_doesNotTakeOverTheRoom() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession intruder = session("intruder");
        state.registerSession(host, "Host", tenantId);
        state.createRoom(roomId, "host");
        state.joinRoom(roomId, "host");
        when(redisTemplate.hasKey("meet:room:" + roomId)).thenReturn(true);

        send(intruder, """
                {"type":"JOIN_ROOM","roomId":"%s","senderName":"Eve","tenantId":"%s","payload":{"isHost":true}}
                """.formatted(roomId, tenantId));

        assertThat(state.isHost(roomId, "intruder")).isFalse();
        assertThat(state.getRoomSessions(roomId)).doesNotContain("intruder");
        assertThat(last("intruder").get("type").asText()).isEqualTo("WAITING");
    }

    @Test
    void offerAnswerAndIce_areRelayedToTarget() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");
        roomWithHostAndGuest(host, guest);

        send(host, "{\"type\":\"OFFER\",\"roomId\":\"" + roomId + "\",\"targetId\":\"guest\",\"payload\":{\"sdp\":\"o\"}}");
        assertThat(last("guest").get("type").asText()).isEqualTo("OFFER");
        assertThat(last("guest").get("senderId").asText()).isEqualTo("host");
        assertThat(last("guest").get("senderName").asText()).isEqualTo("Host");
        assertThat(last("guest").at("/payload/sdp").asText()).isEqualTo("o");

        send(guest, "{\"type\":\"ANSWER\",\"roomId\":\"" + roomId + "\",\"targetId\":\"host\",\"payload\":{\"sdp\":\"a\"}}");
        assertThat(last("host").get("type").asText()).isEqualTo("ANSWER");

        send(guest, "{\"type\":\"ICE_CANDIDATE\",\"roomId\":\"" + roomId + "\",\"targetId\":\"host\",\"payload\":{\"c\":1}}");
        assertThat(last("host").get("type").asText()).isEqualTo("ICE_CANDIDATE");
        assertThat(last("host").get("senderId").asText()).isEqualTo("guest");
    }

    @Test
    void offerToUnknownTarget_isIgnored() throws Exception {
        WebSocketSession host = session("host");
        roomWithHostAndGuest(host, session("guest"));

        assertThatCode(() -> send(host, "{\"type\":\"OFFER\",\"roomId\":\"" + roomId + "\",\"targetId\":\"ghost\"}"))
                .doesNotThrowAnyException();
    }

    @Test
    void chat_isPersistedAndBroadcastToEveryone() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");
        roomWithHostAndGuest(host, guest);

        send(guest, "{\"type\":\"CHAT_MESSAGE\",\"roomId\":\"" + roomId + "\",\"message\":\"Hola\"}");

        verify(roomService).saveMessage(UUID.fromString(roomId), tenantId, "Guest", "Hola");
        assertThat(last("host").get("message").asText()).isEqualTo("Hola");
        assertThat(last("guest").get("message").asText()).isEqualTo("Hola");
        assertThat(last("host").get("senderName").asText()).isEqualTo("Guest");
    }

    @Test
    void chat_persistenceFailure_stillBroadcasts() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");
        roomWithHostAndGuest(host, guest);
        doThrow(new RuntimeException("db down")).when(roomService).saveMessage(any(), any(), any(), any());

        send(guest, "{\"type\":\"CHAT_MESSAGE\",\"roomId\":\"" + roomId + "\",\"message\":\"Hola\"}");

        assertThat(last("host").get("type").asText()).isEqualTo("CHAT_MESSAGE");
    }

    @Test
    void mediaState_isBroadcastExceptToSender() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");
        roomWithHostAndGuest(host, guest);

        send(guest, "{\"type\":\"MUTE_AUDIO\",\"roomId\":\"" + roomId + "\"}");

        assertThat(last("host").get("type").asText()).isEqualTo("MUTE_AUDIO");
        assertThat(inbox.get("guest")).isEmpty();
    }

    @Test
    void admit_byNonHost_isRejected() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");
        roomWithHostAndGuest(host, guest);

        send(guest, "{\"type\":\"ADMIT\",\"roomId\":\"" + roomId + "\",\"targetId\":\"x\"}");

        assertThat(last("guest").get("message").asText()).contains("Only the host can admit");
        verifyNoInteractions(roomService);
    }

    @Test
    void admit_byHost_joinsTargetPersistsAndNotifiesRoom() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession waiting = session("waiting");
        state.registerSession(host, "Host", tenantId);
        state.registerSession(waiting, "Luis", tenantId);
        state.createRoom(roomId, "host");
        state.joinRoom(roomId, "host");
        state.addToWaiting(roomId, "waiting");

        send(host, "{\"type\":\"ADMIT\",\"roomId\":\"" + roomId + "\",\"targetId\":\"waiting\"}");

        assertThat(state.isWaiting(roomId, "waiting")).isFalse();
        assertThat(state.getRoomSessions(roomId)).contains("waiting");
        verify(roomService).addParticipant(UUID.fromString(roomId), tenantId, "Luis");
        assertThat(last("waiting").get("type").asText()).isEqualTo("ADMIT");
        assertThat(last("waiting").at("/payload/yourSessionId").asText()).isEqualTo("waiting");
        assertThat(last("host").get("type").asText()).isEqualTo("PARTICIPANT_JOINED");
        assertThat(last("host").get("senderName").asText()).isEqualTo("Luis");
    }

    @Test
    void reject_byHost_notifiesTarget() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession waiting = session("waiting");
        state.registerSession(host, "Host", tenantId);
        state.registerSession(waiting, "Luis", tenantId);
        state.createRoom(roomId, "host");
        state.addToWaiting(roomId, "waiting");

        send(host, "{\"type\":\"REJECT\",\"roomId\":\"" + roomId + "\",\"targetId\":\"waiting\"}");

        assertThat(last("waiting").get("type").asText()).isEqualTo("REJECT");
        assertThat(state.isWaiting(roomId, "waiting")).isFalse();
    }

    @Test
    void reject_byNonHost_isRejected() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");
        roomWithHostAndGuest(host, guest);

        send(guest, "{\"type\":\"REJECT\",\"roomId\":\"" + roomId + "\",\"targetId\":\"host\"}");

        assertThat(last("guest").get("type").asText()).isEqualTo("ERROR");
    }

    @Test
    void connectionClosed_removesSession() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");
        roomWithHostAndGuest(host, guest);

        handler.afterConnectionClosed(guest, CloseStatus.NORMAL);

        assertThat(state.getSession("guest")).isNull();
        assertThat(state.getRoomSessions(roomId)).doesNotContain("guest");
    }

    @Test
    @DisplayName("BUG-MEET-04: ADMIT de una sesión inexistente no lanza NPE")
    void admit_unknownTarget_doesNotThrow() throws Exception {
        WebSocketSession host = session("host");
        roomWithHostAndGuest(host, session("guest"));

        assertThatCode(() -> send(host, "{\"type\":\"ADMIT\",\"roomId\":\"" + roomId + "\",\"targetId\":\"ghost\"}"))
                .doesNotThrowAnyException();
        assertThat(last("host").get("type").asText()).isEqualTo("ERROR");
        verify(roomService, never()).addParticipant(any(), any(), any());
    }

    @Test
    @DisplayName("BUG-MEET-05: al desconectar se avisa PARTICIPANT_LEFT")
    void connectionClosed_notifiesRemainingParticipants() throws Exception {
        WebSocketSession host = session("host");
        WebSocketSession guest = session("guest");
        roomWithHostAndGuest(host, guest);

        handler.afterConnectionClosed(guest, CloseStatus.NORMAL);

        assertThat(last("host").get("type").asText()).isEqualTo("PARTICIPANT_LEFT");
        verify(roomService).removeParticipant(UUID.fromString(roomId), tenantId, "Guest");
    }

    @Test
    void meetMessageFactories() {
        MeetMessage error = MeetMessage.error("boom");
        assertThat(error.getType()).isEqualTo(MeetMessage.Type.ERROR);
        assertThat(error.getMessage()).isEqualTo("boom");
        assertThat(error.getTimestamp()).isPositive();

        MeetMessage state = MeetMessage.of(MeetMessage.Type.ROOM_CLOSED, "r1", Map.of("k", "v"));
        assertThat(state.getRoomId()).isEqualTo("r1");
        assertThat(state.getPayload()).isEqualTo(Map.of("k", "v"));
    }
}
