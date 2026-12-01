package com.gdg.backend.domain.chat;

import jakarta.persistence.Embeddable;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatParticipant {

    private Long userId;
    private Long lastReadMessageId;

    public void markReadThrough(Long messageId) {
        if (lastReadMessageId == null || lastReadMessageId < messageId) {
            lastReadMessageId = messageId;
        }
    }

    ChatParticipant(Long userId) {
        this.userId = Objects.requireNonNull(userId, "userId");
    }
}
