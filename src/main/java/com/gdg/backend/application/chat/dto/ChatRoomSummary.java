package com.gdg.backend.application.chat.dto;

import java.time.Instant;
import lombok.Value;

@Value
public class ChatRoomSummary {

    String id;
    String postId;
    String postKind;
    /** 상대방 사용자 id. 게시글 완료 처리 때 finderId/ownerId로 보낸다. 탈퇴한 사용자면 null. */
    String participantId;
    String participantName;
    String postTitle;
    String lastMessage;
    Instant updatedAt;
    long unreadCount;
}
