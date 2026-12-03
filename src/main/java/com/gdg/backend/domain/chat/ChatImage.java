package com.gdg.backend.domain.chat;

import com.gdg.backend.domain.common.ImageMediaType;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatImage {
    @Id @GeneratedValue
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private ChatRoom room;
    @Column(nullable = false, length = 10_485_760) // 업로드 한도(10MB)와 같다
    private byte[] data;
    private String mediaType;

    public ChatImage(ChatRoom room, byte[] data) {
        this.room = room;
        this.mediaType = ImageMediaType.detect(data);
        this.data = data;
    }
}
