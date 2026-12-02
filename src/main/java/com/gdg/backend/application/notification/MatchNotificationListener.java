package com.gdg.backend.application.notification;

import com.gdg.backend.application.post.PostCategorized;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** 카테고리 기록이 커밋된 뒤 매칭 알림을 만든다. 알림은 부가 기능이라 실패해도 로그만 남긴다. */
@Slf4j
@Component
@RequiredArgsConstructor
class MatchNotificationListener {

    private final MatchNotificationService service;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onCategorized(PostCategorized event) {
        try {
            service.notifyMatches(event.postId());
        } catch (RuntimeException e) {
            log.warn("매칭 알림 생성에 실패했습니다. postId={}", event.postId(), e);
        }
    }
}
