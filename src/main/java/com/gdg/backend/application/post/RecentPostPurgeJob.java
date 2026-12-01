package com.gdg.backend.application.post;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 오랫동안 접속하지 않은 사용자의 만료된 최근 본 글 기록도 남지 않도록 매일 새벽에 정리한다. */
@Component
@RequiredArgsConstructor
class RecentPostPurgeJob {

    private final PostBookmarkService bookmarks;

    @Scheduled(cron = "0 30 4 * * *")
    void purge() {
        bookmarks.purgeExpired();
    }
}
