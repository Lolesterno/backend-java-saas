package com.platform.meet.websocket;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;

@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MeetMessage {

    public enum Type {
        JOIN_ROOM, ROOM_STATE, PARTICIPANT_JOINED, PARTICIPANT_LEFT, ROOM_CLOSED,

        WAITING, ADMIT, REJECT, KNOCK,

        OFFER, ANSWER, ICE_CANDIDATE,

        CHAT_MESSAGE,

        MUTE_AUDIO, MUTE_VIDEO, UNMUTE_AUDIO, UNMUTE_VIDEO,

        ERROR
    }

    private Type type;
    private String roomId;
    private String senderId;
    private String senderName;
    private String targetId;
    private String tenantId;
    private Object payload;
    private String message;
    private long timestamp;

    public static MeetMessage of(Type type, String roomId, Object payload) {
        return MeetMessage.builder()
                .type(type)
                .roomId(roomId)
                .payload(payload)
                .timestamp(System.currentTimeMillis())
                .build();
    }

    public static MeetMessage error(String message) {
        return MeetMessage.builder()
                .type(Type.ERROR)
                .message(message)
                .timestamp(System.currentTimeMillis())
                .build();
    }

}
