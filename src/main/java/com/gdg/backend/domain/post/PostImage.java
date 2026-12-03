package com.gdg.backend.domain.post;

import com.gdg.backend.domain.common.ImageMediaType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PostImage {

    @Id @GeneratedValue
    private Long id;
    @Column(nullable = false, length = 10_485_760) // 업로드 한도(10MB)와 같다
    private byte[] data;
    private String mediaType;

    public PostImage(byte[] data) {
        this.mediaType = ImageMediaType.detect(data);
        this.data = data;
    }
}
