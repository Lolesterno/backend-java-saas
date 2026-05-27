package com.platform.meet.controller;

import com.platform.meet.dto.*;
import com.platform.meet.service.RoomStateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/meet")
@RequiredArgsConstructor
public class MeetController {

    private final RoomService roomService;
    private final RoomStateService roomStateService;

    @PostMapping("/rooms")
    public ResponseEntity<RoomResponse> createRoom(
            @Valid @RequestBody CreateRoomRequest request,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-User-Id", required = false) String userId
            ) {
        UUID hostId = userId != null ? UUID.fromString(userId) : UUID.randomUUID();
        return ResponseEntity.ok(roomService.createRoom(request, tenantId, hostId));
    }

    @GetMapping("/rooms")
    public ResponseEntity<List<RoomResponse>> listRooms(
            @RequestHeader("X-Tenant-Id") String tenantId
    ) {
        return ResponseEntity.ok(roomService.listRooms(tenantId));
    }

    @GetMapping("/rooms/{roomId}/validate")
    public ResponseEntity<Map<String, Boolean>> validateRoom(@PathVariable String roomId) {
        return ResponseEntity.ok(Map.of("exists", roomStateService.roomExists(roomId)));
    }

    @GetMapping("/rooms/{roomId}/chat")
    public ResponseEntity<List<ChatMessageResponse>> getChatHistory(
            @PathVariable UUID roomId,
            @RequestHeader("X-Tenant-Id") String tenantId
    ) {
        return ResponseEntity.ok(roomService.getChatHistory(roomId, tenantId));
    }

    @GetMapping("/rooms/{roomId}/participants")
    public ResponseEntity<List<ParticipantResponse>> getParticipants(
            @PathVariable UUID roomId,
            @RequestHeader("X-Tenant-Id") String tenantId
    ) {
        return ResponseEntity.ok(roomService.getParticipants(roomId, tenantId));
    }

    @GetMapping("/rooms/{roomId}/live-participants")
    public ResponseEntity<List<Map<String, String>>> getLiveParticipants(
            @PathVariable String roomId
    ) {
        return ResponseEntity.ok(roomStateService.getRoomParticipants(roomId));
    }

}
