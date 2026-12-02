package com.gdg.backend.application.notification;

import com.gdg.backend.domain.notification.Notification;
import com.gdg.backend.domain.notification.NotificationRepository;
import com.gdg.backend.domain.notification.NotificationSettings;
import com.gdg.backend.domain.notification.NotificationSettingsRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostStatus;
import com.gdg.backend.domain.post.PostType;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 새 게시글의 카테고리가 정해지면 같은 카테고리의 열린 반대 유형 글 작성자에게 매칭 알림을 만든다.
 * 새 분실글은 습득글 작성자에게, 새 습득글은 분실글 작성자에게 간다. 임계값 없이 카테고리만 비교하고
 * OTHER는 OTHER끼리만 연결한다. 글 하나당 알림은 한 번만 보내며(수정 후 다시 분류돼도 반복하지 않음),
 * 본인 글과 알림을 끈 사용자는 제외한다.
 */
@Service
@RequiredArgsConstructor
public class MatchNotificationService {

    static final String TITLE = "새로운 매칭 게시글이 있어요";

    private final PostRepository posts;
    private final NotificationRepository notifications;
    private final NotificationSettingsRepository settings;

    /** 만든 알림 개수를 돌려준다. 이미 알린 글이거나 글이 없으면 0이다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int notifyMatches(Long postId) {
        Post post = posts.findLockedById(postId).orElse(null);
        if (post == null || post.getAuthorId() == null || post.getStatus() != PostStatus.OPEN
                || !post.markMatchNotified(OffsetDateTime.now(ZoneOffset.UTC))) {
            return 0;
        }
        PostType wanted = post.getType() == PostType.LOST ? PostType.FOUND : PostType.LOST;
        List<Long> authors = posts.findMatchingAuthorIds(wanted, post.getCategory(), post.getAuthorId());
        Set<Long> muted = settings.findAllById(authors).stream()
                .filter(setting -> !setting.isMatchingNotification())
                .map(NotificationSettings::getUserId)
                .collect(Collectors.toSet());
        String description = post.getType() == PostType.FOUND
                ? "등록하신 분실 글과 관련된 습득 게시글이 올라왔어요."
                : "등록하신 습득 글과 관련된 분실 게시글이 올라왔어요.";
        List<Notification> created = authors.stream()
                .filter(author -> !muted.contains(author))
                .map(author -> new Notification(author, post.getId(), TITLE, description))
                .toList();
        notifications.saveAll(created);
        return created.size();
    }
}
