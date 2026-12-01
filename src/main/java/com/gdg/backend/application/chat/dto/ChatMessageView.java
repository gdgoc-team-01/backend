package com.gdg.backend.application.chat.dto;

import com.gdg.backend.domain.chat.ChatMessage;
import java.time.Instant;
import lombok.Value;

@Value
public class ChatMessageView {

    String id;
    String roomId;
    String senderId;
    ChatMessage.Type messageType;
    String content;
    String imageUrl;
    Instant createdAt;

    public ChatMessageView(ChatMessage message) {
        id = message.getId().toString();
        roomId = message.getRoom().getId().toString();
        senderId = message.getSenderId().toString();
        messageType = message.getMessageType();
        content = message.getContent() == null ? "" : message.getContent();
        imageUrl = message.getImageUrl();
        createdAt = message.getCreatedAt().toInstant();
    }
}
