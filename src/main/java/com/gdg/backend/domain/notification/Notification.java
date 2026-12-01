package com.gdg.backend.domain.notification;

import com.gdg.backend.domain.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 앱 내 알림. 알림을 만드는 쪽(매칭 알림 등)은 별도 작업에서 연결한다. */
@Entity
@Table(name = "notifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private Long postId;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, length = 1000)
    private String description;

    @Column(name = "is_read", nullable = false)
    private boolean read;

    public Notification(Long userId, Long postId, String title, String description) {
        this.userId = userId;
        this.postId = postId;
        this.title = title;
        this.description = description;
    }

    /** 이미 읽은 알림이면 상태를 그대로 둔다. */
    public void markRead() {
        read = true;
    }
}
