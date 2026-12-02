package com.gdg.backend.application.match;

import com.gdg.backend.application.match.dto.FoundMatchCommand;
import com.gdg.backend.application.match.dto.LostMatchCommand;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.match.MatchingAttempt;
import com.gdg.backend.domain.match.MatchingAttemptRepository;
import com.gdg.backend.domain.post.Post;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 매칭을 실행하고 결과를 시도 기록으로 남긴다. AI 호출은 트랜잭션 밖에서 하고,
 * 기록 저장만 별도 트랜잭션으로 처리한다.
 */
@Service
@RequiredArgsConstructor
public class MatchingAttemptService {

    private final MatchService matches;
    private final MatchingAttemptRepository attempts;

    public MatchingAttempt attemptLost(Long userId, LostMatchCommand command, String zoneLabel) {
        requireValidZone(zoneLabel);
        List<Long> candidates = ids(matches.matchLost(command));
        return attempts.save(MatchingAttempt.lost(userId, command.itemName().strip(), zoneLabel,
                command.lastSeenAt(), command.noticedMissingAt(), now(), candidates));
    }

    public MatchingAttempt attemptFound(Long userId, FoundMatchCommand command, String zoneLabel) {
        requireValidZone(zoneLabel);
        List<Long> candidates = ids(matches.matchFound(command));
        return attempts.save(MatchingAttempt.found(userId, command.itemName().strip(), zoneLabel,
                command.foundAt(), now(), candidates));
    }

    public List<MatchingAttempt> history(Long userId) {
        return attempts.findByUserIdOrderByCreatedAtDescIdDesc(userId);
    }

    private static List<Long> ids(List<Post> posts) {
        return posts.stream().map(Post::getId).toList();
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }

    private static void requireValidZone(String zoneLabel) {
        if (zoneLabel != null && !zoneLabel.matches("zone[1-5]")) {
            throw new DomainException("올바른 구역을 선택해주세요.");
        }
    }
}
