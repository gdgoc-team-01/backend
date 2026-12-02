package com.gdg.backend.presentation;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.application.match.MatchingAttemptService;
import com.gdg.backend.domain.match.MatchingAttempt;
import com.gdg.backend.domain.post.PostType;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 매칭 실행과 내 매칭 이력. 응답에는 후보 게시글 ID만 담고 유사도 점수는 내보내지 않는다.
 * 입력(설명, 좌표, 사진)은 저장하지 않으므로 재실행(refresh)은 제공하지 않는다.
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

    @GetMapping
    List<AttemptSummary> history(@AuthenticationPrincipal OidcUser user) {
        Long userId = accounts.getUser(user.getSubject()).getId();
        return attempts.history(userId).stream().map(AttemptSummary::from).toList();
    }

    record AttemptResult(String id, Instant matchedAt, List<String> candidatePostIds) {
        static AttemptResult from(MatchingAttempt attempt) {
            return new AttemptResult(attempt.getId().toString(), attempt.getMatchedAt().toInstant(),
                    candidateIds(attempt));
        }
    }

    record AttemptSummary(String id, String kind, String title, String zoneLabel, PostController.Times time,
                          Instant createdAt, Instant matchedAt, List<String> candidatePostIds) {
        static AttemptSummary from(MatchingAttempt attempt) {
            PostController.Times time = attempt.getKind() == PostType.LOST
                    ? new PostController.Times(attempt.getLastSeenAt(), attempt.getNoticedMissingAt(), null)
                    : new PostController.Times(null, null, attempt.getFoundAt());
            return new AttemptSummary(attempt.getId().toString(),
                    attempt.getKind().name().toLowerCase(Locale.ROOT), attempt.getTitle(), attempt.getZoneLabel(),
                    time, attempt.getCreatedAt().toInstant(), attempt.getMatchedAt().toInstant(),
                    candidateIds(attempt));
        }
    }

    private static List<String> candidateIds(MatchingAttempt attempt) {
        return attempt.getCandidatePostIds().stream().map(String::valueOf).toList();
    }
}
