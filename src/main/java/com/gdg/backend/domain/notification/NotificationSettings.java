package com.gdg.backend.domain.notification;

import com.gdg.backend.domain.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 사용자별 알림 설정. 행이 없으면 기본값(채팅 켬, 매칭 켬, 푸시 끔)으로 본다. */
@Entity
@Table(name = "notification_settings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationSettings extends BaseEntity {

    @Id
    private Long userId;

    private boolean chatNotification = true;
    private boolean matchingNotification = true;
    private boolean pushNotification = false;

    public NotificationSettings(Long userId) {
        this.userId = userId;
    }

    /** null인 값은 바꾸지 않는다. */
    public void update(Boolean chat, Boolean matching, Boolean push) {
        if (chat != null) chatNotification = chat;
        if (matching != null) matchingNotification = matching;
        if (push != null) pushNotification = push;
    }
}
