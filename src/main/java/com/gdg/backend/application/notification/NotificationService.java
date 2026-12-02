package com.gdg.backend.application.notification;

import com.gdg.backend.application.NotFoundException;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.notification.Notification;
import com.gdg.backend.domain.notification.NotificationRepository;
import com.gdg.backend.domain.notification.NotificationSettings;
import com.gdg.backend.domain.notification.NotificationSettingsRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notifications;
    private final NotificationSettingsRepository settings;

    @Transactional(readOnly = true)
    public NotificationSettings settings(Long userId) {
        return settings.findById(userId).orElseGet(() -> new NotificationSettings(userId));
    }

    @Transactional
    public NotificationSettings updateSettings(Long userId, Boolean chat, Boolean matching, Boolean push) {
        if (chat == null && matching == null && push == null) {
            throw new DomainException("변경할 값을 하나 이상 보내주세요.");
        }
        NotificationSettings current = settings.findById(userId).orElseGet(() -> new NotificationSettings(userId));
        current.update(chat, matching, push);
        return settings.save(current);
    }

    @Transactional(readOnly = true)
    public List<Notification> list(Long userId) {
        return notifications.findByUserIdOrderByCreatedAtDescIdDesc(userId);
    }

    @Transactional
    public void markRead(Long userId, Long notificationId) {
        notifications.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new NotFoundException("알림을 찾을 수 없습니다."))
                .markRead();
    }
}
