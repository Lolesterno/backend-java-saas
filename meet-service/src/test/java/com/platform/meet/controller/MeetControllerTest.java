package com.platform.meet.controller;


import com.platform.meet.dto.*;
import com.platform.meet.service.RoomStateService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MeetController.class)
class MeetControllerTest {

    @Autowired MockMvc mockMvc;
    @MockBean RoomService roomService;
    @MockBean RoomStateService roomStateService;

    private final String tenantId = UUID.randomUUID().toString();
    private final UUID roomId = UUID.randomUUID();

    private RoomResponse room() {
        return new RoomResponse(roomId, "Entrega", "Ana", "ACTIVE", null, null, 1);
    }

    @Test
    void createRoom_usesUserHeaderAsHost() throws Exception {
        UUID userId = UUID.randomUUID();
        when(roomService.createRoom(any(), eq(tenantId), eq(userId))).thenReturn(room());

        mockMvc.perform(post("/meet/rooms").header("X-Tenant-Id", tenantId).header("X-User-Id", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Entrega\",\"hostname\":\"Ana\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(roomId.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void createRoom_withoutUser_generatesHostId() throws Exception {
        when(roomService.createRoom(any(), eq(tenantId), notNull())).thenReturn(room());

        mockMvc.perform(post("/meet/rooms").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Entrega\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void createRoom_blankName_returns400() throws Exception {
        mockMvc.perform(post("/meet/rooms").header("X-Tenant-Id", tenantId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(roomService);
    }

    @Test
    void createRoom_withoutTenant_returns400() throws Exception {
        mockMvc.perform(post("/meet/rooms")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Entrega\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listRooms() throws Exception {
        when(roomService.listRooms(tenantId)).thenReturn(List.of(room()));

        mockMvc.perform(get("/meet/rooms").header("X-Tenant-Id", tenantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void validateRoom() throws Exception {
        when(roomStateService.roomExists("abc")).thenReturn(true);

        mockMvc.perform(get("/meet/rooms/abc/validate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists").value(true));
    }

    @Test
    void chatParticipantsAndLiveParticipants() throws Exception {
        when(roomService.getChatHistory(roomId, tenantId))
                .thenReturn(List.of(new ChatMessageResponse(UUID.randomUUID(), "Ana", "Hola", null)));
        when(roomService.getParticipants(roomId, tenantId))
                .thenReturn(List.of(new ParticipantResponse(UUID.randomUUID(), "Ana", "HOST", null, null, null)));
        when(roomStateService.getRoomParticipants(roomId.toString()))
                .thenReturn(List.of(Map.of("sessionId", "s1", "name", "Ana")));

        mockMvc.perform(get("/meet/rooms/{id}/chat", roomId).header("X-Tenant-Id", tenantId))
                .andExpect(jsonPath("$[0].message").value("Hola"));
        mockMvc.perform(get("/meet/rooms/{id}/participants", roomId).header("X-Tenant-Id", tenantId))
                .andExpect(jsonPath("$[0].role").value("HOST"));
        mockMvc.perform(get("/meet/rooms/{id}/live-participants", roomId))
                .andExpect(jsonPath("$[0].sessionId").value("s1"));
    }

    @Test
    void chat_invalidRoomId_returns400() throws Exception {
        mockMvc.perform(get("/meet/rooms/not-a-uuid/chat").header("X-Tenant-Id", tenantId))
                .andExpect(status().isBadRequest());
    }

    // --- BUG-GEN-01: respuestas de error (ProblemDetail) ---

    @Test
    void businessError_returns400() throws Exception {
        when(roomService.listRooms(any())).thenThrow(new IllegalArgumentException("Invalid tenant id: must be a UUID"));

        mockMvc.perform(get("/meet/rooms").header("X-Tenant-Id", tenantId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid tenant id: must be a UUID"));
    }

    @Test
    void unexpectedError_returns500WithoutInternals() throws Exception {
        when(roomService.listRooms(any())).thenThrow(new RuntimeException("redis://meet-redis:6379 timeout"));

        mockMvc.perform(get("/meet/rooms").header("X-Tenant-Id", tenantId))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Internal server error"));
    }
}
