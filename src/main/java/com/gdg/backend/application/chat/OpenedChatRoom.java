package com.gdg.backend.application.chat;

import com.gdg.backend.domain.chat.ChatRoom;
import lombok.Value;

@Value
class OpenedChatRoom {

    ChatRoom room;
    boolean created;
}
