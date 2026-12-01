package com.gdg.backend.domain.chat;

import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "chat_messages", indexes = @Index(columnList = "room_id, id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatMessage extends BaseEntity {

    public enum Type {
        TEXT("string"), IMAGE("image"), BOTH("both");

        private final String apiValue;

        Type(String apiValue) {
            this.apiValue = apiValue;
        }

        @com.fasterxml.jackson.annotation.JsonValue
        public String apiValue() {
            return apiValue;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private ChatRoom room;

    @Column(nullable = false)
    private Long senderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type messageType;

    @Column(columnDefinition = "text")
    private String content;

    @Column(columnDefinition = "text")
    private String imageUrl;

    public ChatMessage(ChatRoom room, Long senderId, String content, String imageUrl) {
        if (!senderId.equals(room.getAuthor().getUserId()) && !senderId.equals(room.getRequester().getUserId())) {
            throw new DomainException("채팅방 참여자만 메시지를 보낼 수 있습니다.");
        }
        this.senderId = senderId;
        this.room = room;
        this.content = content == null || content.isBlank() ? null : content;
        this.imageUrl = imageUrl == null || imageUrl.isBlank() ? null : imageUrl;
        if (this.content == null && this.imageUrl == null) {
            throw new DomainException("메시지 내용이나 이미지가 필요합니다.");
        }
        if (this.imageUrl == null) {
            messageType = Type.TEXT;
        } else {
            messageType = this.content == null ? Type.IMAGE : Type.BOTH;
        }
    }
}
