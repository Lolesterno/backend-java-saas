package com.platform.meet.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.meet.dto.RoomService;
import com.platform.meet.service.RoomStateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import com.platform.shared.tenant.TenantIds;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class SignalingHandler extends TextWebSocketHandler {

    private final RoomStateService roomState;
    private final RoomService roomService;
    private final ObjectMapper objectMapper;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        log.info("WebSocket connected: {}", session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        MeetMessage msg = objectMapper.readValue(message.getPayload(), MeetMessage.class);
        log.debug("Message received: {} from {}", msg.getType(), session.getId());

        switch (msg.getType()) {
            case JOIN_ROOM -> handleJoin(session, msg);
            case OFFER -> handleOffer(session, msg);
            case ANSWER -> handleAnswer(session, msg);
            case ICE_CANDIDATE -> handleIceCandidate(session, msg);
            case CHAT_MESSAGE -> handleChat(session, msg);
            case ADMIT -> handleAdmit(session, msg);
            case REJECT -> handleReject(session, msg);
            case MUTE_AUDIO, UNMUTE_AUDIO, MUTE_VIDEO, UNMUTE_VIDEO -> handleMediaState(session, msg);
            default -> log.warn("Unknown message type: {}", msg.getType());
        }
    }

    private void handleJoin(WebSocketSession session, MeetMessage msg) throws Exception {
        String roomId = msg.getRoomId();
        String name = msg.getSenderName() != null ? msg.getSenderName() : "Anonimo";
        String tenantId = msg.getTenantId();
        boolean isHost = msg.getPayload() instanceof Map<?,?> m &&
                Boolean.TRUE.equals(m.get("isHost"));

        // BUG-MEET-06: sin tenant válido registerSession lanzaba NPE
        if (!TenantIds.isValid(tenantId)) {
            send(session, MeetMessage.error("A valid tenantId is required"));
            return;
        }

        roomState.registerSession(session, name, tenantId);

        if (!roomState.roomExists(roomId)) {
           if(isHost) {
               roomState.createRoom(roomId, session.getId());
               roomState.joinRoom(roomId, session.getId());

               send(session, MeetMessage.builder()
                       .type(MeetMessage.Type.ROOM_STATE)
                       .roomId(roomId)
                       .payload(Map.of(
                               "role", "host",
                               "participants", roomState.getRoomParticipants(roomId)
                       ))
                       .timestamp(System.currentTimeMillis())
                       .build()
               );
           } else {
               send(session, MeetMessage.error("Room not found"));
           }
           return;
        }

        // La sala ya existe: cualquiera que llegue (aunque diga ser host) espera a que el host lo admita.
        // Antes la condición estaba invertida y el invitado no recibía nada (BUG-MEET-02).
        if (isHost) {
            log.warn("Session {} claimed host on existing room {}; treated as guest", session.getId(), roomId);
        }
        roomState.addToWaiting(roomId, session.getId());
        send(session, MeetMessage.builder()
                .type(MeetMessage.Type.WAITING)
                .roomId(roomId)
                .message("Esperando a ser admitido...")
                .timestamp(System.currentTimeMillis())
                .build()
        );

        String hostSessionId = roomState.getHostSession(roomId);
        WebSocketSession hostSession = hostSessionId != null ? roomState.getSession(hostSessionId) : null;
        if (hostSession != null && hostSession.isOpen()) {
            send(hostSession, MeetMessage.builder()
                    .type(MeetMessage.Type.KNOCK)
                    .roomId(roomId)
                    .senderId(session.getId())
                    .senderName(name)
                    .timestamp(System.currentTimeMillis())
                    .build()
            );
        }
    }

    private void handleAdmit(WebSocketSession session, MeetMessage msg) throws Exception {
        String roomId = msg.getRoomId();
        String targetSessionId = msg.getTargetId();

        if (!roomState.isHost(roomId, session.getId())) {
            send(session, MeetMessage.error("Only the host can admit participants"));
            return;
        }

        WebSocketSession targetSession = roomState.getSession(targetSessionId);
        if (targetSession == null || !targetSession.isOpen()) {
            send(session, MeetMessage.error("Participant not found"));
            return; // BUG-MEET-04
        }

        roomState.removeFromWaiting(roomId, targetSessionId);
        roomState.joinRoom(roomId, targetSessionId);

        String tenantId = roomState.getSessionTenant(targetSessionId);
        String name = roomState.getSessionName(targetSessionId);

        try {
            roomService.addParticipant(UUID.fromString(roomId), tenantId, name);
        } catch (Exception e) {
            log.error("Failed to save participant to DB: {}", e.getMessage());
        }

        send(targetSession, MeetMessage.builder()
                .type(MeetMessage.Type.ADMIT)
                .roomId(roomId)
                .payload(Map.of(
                        "participants", roomState.getRoomParticipants(roomId),
                        "yourSessionId", targetSessionId
                ))
                .timestamp(System.currentTimeMillis())
                .build()
        );

        broadcastToRoom(roomId, MeetMessage.builder()
                .type(MeetMessage.Type.PARTICIPANT_JOINED)
                .roomId(roomId)
                .senderId(targetSessionId)
                .senderName(name)
                .timestamp(System.currentTimeMillis())
                .build(), targetSessionId
        );
    }

    private void handleReject(WebSocketSession session, MeetMessage msg) throws Exception {
        String roomId = msg.getRoomId();
        String targetSessionId = msg.getTargetId();

        if(!roomState.isHost(roomId, session.getId())) {
            send(session, MeetMessage.error("Only the host can reject participants"));
            return;
        }

        roomState.removeFromWaiting(roomId, targetSessionId);
        WebSocketSession targetSession = roomState.getSession(targetSessionId);
        if (targetSession != null && targetSession.isOpen()) {
            send(targetSession, MeetMessage.builder()
                    .type(MeetMessage.Type.REJECT)
                    .roomId(roomId)
                    .message("Tu solicitud de ingreso fue rechazada")
                    .timestamp(System.currentTimeMillis())
                    .build()
            );
        }
    }

    private void handleOffer(WebSocketSession session, MeetMessage msg) throws Exception {
        WebSocketSession target = roomState.getSession(msg.getTargetId());
        if (target != null && target.isOpen()) {
            send(target, MeetMessage.builder()
                    .type(MeetMessage.Type.OFFER)
                    .roomId(msg.getRoomId())
                    .senderId(session.getId())
                    .senderName(roomState.getSessionName(session.getId()))
                    .payload(msg.getPayload())
                    .timestamp(System.currentTimeMillis())
                    .build()
            );
        }
    }

    private void handleAnswer(WebSocketSession session, MeetMessage msg) throws Exception {
        WebSocketSession target = roomState.getSession(msg.getTargetId());
        if (target != null && target.isOpen()) {
            send(target, MeetMessage.builder()
                    .type(MeetMessage.Type.ANSWER)
                    .roomId(msg.getRoomId())
                    .senderId(session.getId())
                    .payload(msg.getPayload())
                    .timestamp(System.currentTimeMillis())
                    .build());
        }
    }

    private void handleIceCandidate(WebSocketSession session, MeetMessage msg) throws Exception {
        WebSocketSession target = roomState.getSession(msg.getTargetId());
        if (target != null && target.isOpen()) {
            send(target, MeetMessage.builder()
                    .type(MeetMessage.Type.ICE_CANDIDATE)
                    .roomId(msg.getRoomId())
                    .senderId(session.getId())
                    .payload(msg.getPayload())
                    .timestamp(System.currentTimeMillis())
                    .build());
        }
    }

    private void handleChat(WebSocketSession session, MeetMessage msg) throws Exception {
        String roomId = msg.getRoomId();
        String name = roomState.getSessionName(session.getId());
        String tenantId = roomState.getSessionTenant(session.getId());
        String text = msg.getMessage();

        try {
            roomService.saveMessage(UUID.fromString(roomId), tenantId, name, text);
        } catch (Exception e) {
            log.error("Failed to save chat message: {}", e.getMessage());
        }

        broadcastToRoom(roomId, MeetMessage.builder()
                .type(MeetMessage.Type.CHAT_MESSAGE)
                .roomId(roomId)
                .senderId(session.getId())
                .senderName(name)
                .message(text)
                .timestamp(System.currentTimeMillis())
                .build(), null);
    }

    private void handleMediaState(WebSocketSession session, MeetMessage msg) throws Exception {
        broadcastToRoom(msg.getRoomId(), MeetMessage.builder()
                .type(msg.getType())
                .roomId(msg.getRoomId())
                .senderId(session.getId())
                .senderName(roomState.getSessionName(session.getId()))
                .timestamp(System.currentTimeMillis())
                .build(), session.getId());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String sessionId = session.getId();
        String name = roomState.getSessionName(sessionId);
        String tenantId = roomState.getSessionTenant(sessionId);

        // BUG-MEET-05: se iteraba getRoomSessions("") (siempre vacío) y nunca se avisaba la salida
        String roomId = roomState.getSessionRoom(sessionId);
        if (roomId != null && roomState.getRoomSessions(roomId).contains(sessionId)) {
            try {
                roomService.removeParticipant(UUID.fromString(roomId), tenantId, name);
            } catch (Exception e) {
                log.error("Failed to remove participant from DB: {}", e.getMessage());
            }

            broadcastToRoom(roomId, MeetMessage.builder()
                    .type(MeetMessage.Type.PARTICIPANT_LEFT)
                    .roomId(roomId)
                    .senderId(sessionId)
                    .senderName(name)
                    .timestamp(System.currentTimeMillis())
                    .build(), sessionId);
        }

        roomState.removeSession(sessionId);
        log.info("WebSocket disconnected: {} ({})", sessionId, name);
    }

    private void broadcastToRoom(String roomId, MeetMessage msg, String excludeSessionId) {
        roomState.getRoomSessions(roomId).forEach(sid -> {
            if (sid.equals(excludeSessionId)) return;
            WebSocketSession s = roomState.getSession(sid);
            if (s != null && s.isOpen()) {
                try { send(s, msg); } catch (Exception e) {
                    log.error("Failed to send to {}: {}", sid, e.getMessage());
                }
            }
        });
    }

    private void send(WebSocketSession session, MeetMessage msg) throws Exception {
        synchronized (session) {
            if (session.isOpen()) {
                session.sendMessage(new TextMessage(objectMapper.writeValueAsString(msg)));
            }
        }
    }

}
