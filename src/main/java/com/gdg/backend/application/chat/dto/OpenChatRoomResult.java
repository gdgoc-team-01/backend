package com.gdg.backend.application.chat.dto;

import lombok.Value;

@Value
public class OpenChatRoomResult {

    ChatRoomSummary chatRoomSummary;
    boolean created;
}
