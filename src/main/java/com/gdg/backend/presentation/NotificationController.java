package com.gdg.backend.presentation;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.application.notification.NotificationService;
import com.gdg.backend.domain.notification.Notification;
import com.gdg.backend.domain.notification.NotificationSettings;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
class NotificationController {

    private final LoginService accounts;
    private final NotificationService notifications;

    @GetMapping("/notification-settings")
    SettingsView settings(@AuthenticationPrincipal OidcUser user) {
        return SettingsView.from(notifications.settings(userId(user)));
    }

    @PatchMapping("/notification-settings")
    SettingsView updateSettings(@AuthenticationPrincipal OidcUser user, @RequestBody SettingsRequest request) {
        return SettingsView.from(notifications.updateSettings(userId(user), request.chatNotification(),
                request.matchingNotification(), request.pushNotification()));
    }

    @GetMapping("/notifications")
    List<NotificationView> list(@AuthenticationPrincipal OidcUser user) {
        return notifications.list(userId(user)).stream().map(NotificationView::from).toList();
    }

    @PatchMapping("/notifications/{notificationId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markRead(@AuthenticationPrincipal OidcUser user, @PathVariable Long notificationId) {
        notifications.markRead(userId(user), notificationId);
    }

    private Long userId(OidcUser user) {
        return accounts.getUser(user.getSubject()).getId();
    }

    record SettingsRequest(Boolean chatNotification, Boolean matchingNotification, Boolean pushNotification) {}

    record SettingsView(boolean chatNotification, boolean matchingNotification, boolean pushNotification) {
        static SettingsView from(NotificationSettings settings) {
            return new SettingsView(settings.isChatNotification(), settings.isMatchingNotification(),
                    settings.isPushNotification());
        }
    }

    record NotificationView(String id, String postId, String title, String description, Instant createdAt,
                            boolean read) {
        static NotificationView from(Notification notification) {
            return new NotificationView(notification.getId().toString(), notification.getPostId().toString(),
                    notification.getTitle(), notification.getDescription(),
                    notification.getCreatedAt().toInstant(), notification.isRead());
        }
    }
}
