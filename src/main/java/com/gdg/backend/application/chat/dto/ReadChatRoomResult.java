package com.gdg.backend.application.chat.dto;

import lombok.Value;

@Value
public class ReadChatRoomResult {
    String roomId;
    long unreadCount;
}
