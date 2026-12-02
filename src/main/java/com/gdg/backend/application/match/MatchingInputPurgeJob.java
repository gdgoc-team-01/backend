package com.gdg.backend.application.match;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 보관 기간(7일)이 지난 매칭 시도의 입력(설명, 좌표, 가려진 사진)을 매일 새벽에 지운다. */
@Component
@RequiredArgsConstructor
class MatchingInputPurgeJob {

    private final MatchingAttemptService attempts;

    @Scheduled(cron = "0 40 4 * * *")
    void purge() {
        attempts.purgeExpiredInputs();
    }
}
