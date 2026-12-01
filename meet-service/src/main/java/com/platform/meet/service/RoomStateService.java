package com.platform.meet.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.WebSocketSession;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoomStateService {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    private final ConcurrentHashMap<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, Set<String>> roomSessions = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, String> sessionRoom = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, String> sessionNames = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, String> sessionTenants = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, String> roomHosts = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, Set<String>> waitingRooms = new ConcurrentHashMap<>();

    private static final int ROOM_TTL_HOURS = 2;
    /** Misma clave para escribir, consultar y borrar la sala (BUG-MEET-01). */
    static final String ROOM_KEY_PREFIX = "meet:room:";

    public void registerSession(WebSocketSession session, String name, String tenantId) {
        sessions.put(session.getId(), session);
        sessionNames.put(session.getId(), name);
        sessionTenants.put(session.getId(), tenantId);
        log.debug("Session registered: {} ({})", session.getId(), name);
    }

    public void removeSession(String sessionId) {
        String roomId = sessionRoom.remove(sessionId);

        if(roomId != null) {
            Set<String> room = roomSessions.get(roomId);
            if (room != null) room.remove(sessionId);
            // BUG-MEET-03: Set.of() es inmutable; una sala sin sala de espera lanzaba UnsupportedOperationException
            Set<String> waiting = waitingRooms.get(roomId);
            if (waiting != null) waiting.remove(sessionId);
        }
        sessions.remove(sessionId);
        sessionNames.remove(sessionId);
        sessionTenants.remove(sessionId);
    }

    public WebSocketSession getSession(String sessionId) {
        return sessions.get(sessionId);
    }

    public String getSessionName(String sessionId) {
        return sessionNames.getOrDefault(sessionId, "Anonimo");
    }

    /** Sala en la que está la sesión, o null. */
    public String getSessionRoom(String sessionId) {
        return sessionRoom.get(sessionId);
    }

    public String getSessionTenant(String sessionId) {
        return sessionTenants.get(sessionId);
    }

    public void createRoom(String roomId, String hostSessionId) {
        roomSessions.put(roomId, ConcurrentHashMap.newKeySet());
        waitingRooms.put(roomId, ConcurrentHashMap.newKeySet());
        roomHosts.put(roomId, hostSessionId);

        redisTemplate.opsForValue().set(
                ROOM_KEY_PREFIX + roomId, hostSessionId, ROOM_TTL_HOURS, TimeUnit.HOURS
        );
        log.info("Room created: {} by host {}", roomId, hostSessionId);
    }

    public void joinRoom(String roomId, String sessionId) {
        roomSessions.computeIfAbsent(roomId, k -> ConcurrentHashMap.newKeySet()).add(sessionId);
        sessionRoom.put(sessionId, roomId);
    }

    public void leaveRoom(String roomId, String sessionId) {
        Set<String> room = roomSessions.get(roomId);
        if (room != null) room.remove(sessionId);
        sessionRoom.remove(sessionId);
    }

    public boolean isHost(String roomId, String sessionId) {
        return sessionId.equals(roomHosts.get(roomId));
    }

    public String getHostSession(String roomId) {
        return  roomHosts.get(roomId);
    }

    public boolean roomExists(String roomId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(ROOM_KEY_PREFIX + roomId));
    }

    public Set<String> getRoomSessions(String roomId) {
        return roomSessions.getOrDefault(roomId, Set.of());
    }

    public List<Map<String, String>> getRoomParticipants(String roomId) {
        return getRoomSessions(roomId).stream()
                .map(sid -> Map.of(
                        "sessionId", sid,
                        "name", getSessionName(sid)
                ))
                .toList();
    }

    public void closeRoom(String roomId) {
        roomSessions.remove(roomId);
        waitingRooms.remove(roomId);
        roomHosts.remove(roomId);
        redisTemplate.delete(ROOM_KEY_PREFIX + roomId);
        log.info("Room closed: {}", roomId);
    }

    public void addToWaiting(String roomId, String sessionId) {
        waitingRooms.computeIfAbsent(roomId, k -> ConcurrentHashMap.newKeySet()).add(sessionId);
    }

    public void removeFromWaiting(String roomId, String sessionId) {
        Set<String> waiting = waitingRooms.get(roomId);
        if (waiting != null) waiting.remove(sessionId);
    }

    public boolean isWaiting(String roomId, String sessionId) {
        return waitingRooms.getOrDefault(roomId, Set.of()).contains(sessionId);
    }

}
