package com.gdg.backend.application.chat.dto;

import java.time.Instant;
import lombok.Value;

@Value
public class ChatRoomSummary {

    String id;
    String postId;
    String postKind;
    String participantName;
    String postTitle;
    String lastMessage;
    Instant updatedAt;
    long unreadCount;
}
