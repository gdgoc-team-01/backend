package com.gdg.backend.presentation;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.gdg.backend.application.LoginService;
import com.gdg.backend.application.match.MatchingAttemptService;
import com.gdg.backend.domain.match.MatchingAttempt;
import com.gdg.backend.domain.post.PostType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 매칭 실행, 재실행, 내 매칭 이력. 응답에는 후보 게시글 ID만 담고 유사도 점수는 내보내지 않는다.
 * 재실행을 위해 입력(설명, 좌표, 가려진 사진)을 7일 동안만 보관하며, 이력 요약은 그 뒤에도 남는다.
 */
@RestController
@RequestMapping("/api/matching/attempts")
@RequiredArgsConstructor
class MatchingAttemptController {

    private final LoginService accounts;
    private final MatchDraftParser drafts;
    private final MatchingAttemptService attempts;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    AttemptResult create(@AuthenticationPrincipal OidcUser user, @ModelAttribute MatchController.MatchForm form) {
        Long userId = accounts.getUser(user.getSubject()).getId();
        MatchDraftParser.MatchDraft draft = drafts.parse(form);
        MatchingAttempt attempt = draft.kind() == PostType.LOST
                ? attempts.attemptLost(userId, draft.lost(), form.zoneLabel())
                : attempts.attemptFound(userId, draft.found(), form.zoneLabel());
        return AttemptResult.from(attempt);
    }

    /** 보관한 입력으로 같은 매칭을 다시 실행한다. 보관 기간이 지났으면 410이다. */
    @PostMapping("/{attemptId}/refresh")
    AttemptResult refresh(@AuthenticationPrincipal OidcUser user, @PathVariable Long attemptId) {
        Long userId = accounts.getUser(user.getSubject()).getId();
        return AttemptResult.from(attempts.refresh(userId, attemptId));
    }

    /** 본인의 매칭 시도와 보관한 입력을 모두 삭제한다. */
    @DeleteMapping("/{attemptId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal OidcUser user, @PathVariable Long attemptId) {
        attempts.delete(accounts.getUser(user.getSubject()).getId(), attemptId);
    }

    @GetMapping
    List<AttemptSummary> history(@AuthenticationPrincipal OidcUser user) {
        Long userId = accounts.getUser(user.getSubject()).getId();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return attempts.history(userId).stream().map(attempt -> AttemptSummary.from(attempt, now)).toList();
    }

    record AttemptResult(String id, Instant matchedAt, List<String> candidatePostIds) {
        static AttemptResult from(MatchingAttempt attempt) {
            return new AttemptResult(attempt.getId().toString(), attempt.getMatchedAt().toInstant(),
                    candidateIds(attempt));
        }
    }

    /** refreshableUntil은 재실행할 수 있는 마지막 시각이며, 보관 기간이 지났으면 생략된다. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record AttemptSummary(String id, String kind, String title, String zoneLabel, PostController.Times time,
                          Instant createdAt, Instant matchedAt, List<String> candidatePostIds,
                          Instant refreshableUntil) {
        static AttemptSummary from(MatchingAttempt attempt, OffsetDateTime now) {
            PostController.Times time = attempt.getKind() == PostType.LOST
                    ? new PostController.Times(attempt.getLastSeenAt(), attempt.getNoticedMissingAt(), null)
                    : new PostController.Times(null, null, attempt.getFoundAt());
            Instant refreshableUntil = attempt.hasInput(now) ? attempt.getInputExpiresAt().toInstant() : null;
            return new AttemptSummary(attempt.getId().toString(),
                    attempt.getKind().name().toLowerCase(Locale.ROOT), attempt.getTitle(), attempt.getZoneLabel(),
                    time, attempt.getCreatedAt().toInstant(), attempt.getMatchedAt().toInstant(),
                    candidateIds(attempt), refreshableUntil);
        }
    }

    private static List<String> candidateIds(MatchingAttempt attempt) {
        return attempt.getCandidatePostIds().stream().map(String::valueOf).toList();
    }
}
