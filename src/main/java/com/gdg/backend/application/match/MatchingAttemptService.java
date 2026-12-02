package com.gdg.backend.application.match;

import com.gdg.backend.application.AttemptExpiredException;
import com.gdg.backend.application.NotFoundException;
import com.gdg.backend.application.match.dto.FoundMatchCommand;
import com.gdg.backend.application.match.dto.LostMatchCommand;
import com.gdg.backend.application.match.dto.MapPoint;
import com.gdg.backend.application.post.ImageMaskingService;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.common.ImageMediaType;
import com.gdg.backend.domain.match.MatchingAttempt;
import com.gdg.backend.domain.match.MatchingAttemptRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostImage;
import com.gdg.backend.domain.post.PostType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 매칭을 실행하고 결과를 시도 기록으로 남긴다. 재실행을 위해 입력(설명, 좌표, 가려진 사진)을
 * {@value #INPUT_RETENTION_DAYS}일 동안 보관하고 기간이 지나면 지운다. 습득 사진은 서버에서 가린
 * 것만 AI 매칭에 쓰고 보관하며 원본은 남기지 않는다. AI 호출은 트랜잭션 밖에서 하고, 저장은 각각
 * 따로 커밋한다.
 */
@Service
@RequiredArgsConstructor
public class MatchingAttemptService {

    static final int INPUT_RETENTION_DAYS = 7;
    private static final Duration INPUT_RETENTION = Duration.ofDays(INPUT_RETENTION_DAYS);

    private final MatchService matches;
    private final MatchingAttemptRepository attempts;
    private final ImageMaskingService masking;
    private final TransactionTemplate transactions;

    @PersistenceContext
    private EntityManager entityManager;

    public MatchingAttempt attemptLost(Long userId, LostMatchCommand command, String zoneLabel) {
        requireValidZone(zoneLabel);
        List<Long> candidates = ids(matches.matchLost(command));
        OffsetDateTime now = now();
        MatchingAttempt attempt = MatchingAttempt.lost(userId, command.itemName().strip(), zoneLabel,
                command.lastSeenAt(), command.noticedMissingAt(), now, candidates);
        attempt.storeInput(command.description(), command.location().x(), command.location().y(), null,
                now.plus(INPUT_RETENTION));
        return attempts.save(attempt);
    }

    public MatchingAttempt attemptFound(Long userId, FoundMatchCommand command, String zoneLabel) {
        requireValidZone(zoneLabel);
        byte[] original = bytes(command);
        byte[] masked = masking.mask(original, ImageMediaType.detect(original));
        FoundMatchCommand maskedCommand = command.withImage(
                new InMemoryMultipartFile(masked, ImageMediaType.detect(masked)));
        List<Long> candidates = ids(matches.matchFound(maskedCommand));
        OffsetDateTime now = now();
        MatchingAttempt attempt = MatchingAttempt.found(userId, command.itemName().strip(), zoneLabel,
                command.foundAt(), now, candidates);
        attempt.storeInput(command.description(), command.location().x(), command.location().y(),
                new PostImage(masked), now.plus(INPUT_RETENTION));
        return attempts.save(attempt);
    }

    /**
     * 보관한 입력으로 같은 매칭을 다시 실행해 후보를 갱신한다. 보관 기간은 늘리지 않는다.
     * AI 호출이 실패하면 이전 결과를 그대로 둔다.
     */
    public MatchingAttempt refresh(Long userId, Long attemptId) {
        MatchingAttempt attempt = owned(userId, attemptId);
        requireRefreshable(attempt, now());
        MapPoint location = new MapPoint(attempt.getLocationX(), attempt.getLocationY());
        List<Post> found;
        if (attempt.getKind() == PostType.LOST) {
            found = matches.matchLost(new LostMatchCommand(attempt.getTitle(), attempt.getDescription(),
                    attempt.getLastSeenAt(), attempt.getNoticedMissingAt(), location));
        } else {
            PostImage image = attempt.getImage();
            if (image == null) {
                throw new DomainException("보관한 사진이 없어 다시 실행할 수 없습니다.");
            }
            found = matches.matchFound(new FoundMatchCommand(attempt.getTitle(), attempt.getDescription(),
                    new InMemoryMultipartFile(image.getData(), image.getMediaType()), attempt.getFoundAt(),
                    location));
        }
        List<Long> candidates = ids(found);
        return transactions.execute(status -> {
            MatchingAttempt current = lockedAttempt(userId, attemptId);
            OffsetDateTime matchedAt = now();
            requireRefreshable(current, matchedAt);
            current.refresh(candidates, matchedAt);
            return current;
        });
    }

    /** 본인의 시도와 보관한 입력을 모두 삭제한다. */
    @Transactional
    public void delete(Long userId, Long attemptId) {
        attempts.delete(lockedAttempt(userId, attemptId));
    }

    public List<MatchingAttempt> history(Long userId) {
        return attempts.findByUserIdOrderByCreatedAtDescIdDesc(userId);
    }

    /** 보관 기간이 지난 입력을 지운다. 이력(요약)은 남긴다. 지운 시도의 개수를 돌려준다. */
    @Transactional
    public int purgeExpiredInputs() {
        List<MatchingAttempt> expired = attempts.findByInputExpiresAtBefore(now());
        expired.forEach(MatchingAttempt::clearInput);
        return expired.size();
    }

    private MatchingAttempt owned(Long userId, Long attemptId) {
        return attempts.findWithImageByIdAndUserId(attemptId, userId)
                .orElseThrow(() -> new NotFoundException("매칭 시도를 찾을 수 없습니다."));
    }

    private MatchingAttempt lockedAttempt(Long userId, Long attemptId) {
        MatchingAttempt attempt = attempts.findLockedByIdAndUserId(attemptId, userId)
                .orElseThrow(() -> new NotFoundException("매칭 시도를 찾을 수 없습니다."));
        // Open EntityManager in View may still hold the pre-AI copy.
        entityManager.refresh(attempt, LockModeType.PESSIMISTIC_WRITE);
        return attempt;
    }

    private static void requireRefreshable(MatchingAttempt attempt, OffsetDateTime time) {
        if (!attempt.hasInput(time)) {
            throw new AttemptExpiredException("보관 기간이 지나 다시 실행할 수 없습니다. 새로 매칭해주세요.");
        }
    }

    private static byte[] bytes(FoundMatchCommand command) {
        try {
            return command.image().getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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
