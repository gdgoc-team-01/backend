package com.gdg.backend.domain.match;

import com.gdg.backend.domain.common.BaseEntity;
import com.gdg.backend.domain.post.PostImage;
import com.gdg.backend.domain.post.PostType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 사용자의 AI 매칭 시도 기록. 이력 화면에 필요한 요약(제목, 구역, 시간, 후보 게시글 ID)은 계속 남기고,
 * 재실행에 필요한 입력(설명, 좌표, 가려진 사진)은 보관 기간이 지나면 지운다.
 */
@Entity
@Table(name = "matching_attempts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MatchingAttempt extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PostType kind;

    @Column(nullable = false)
    private String title;

    private String zoneLabel;

    private OffsetDateTime lastSeenAt;

    private OffsetDateTime noticedMissingAt;

    private OffsetDateTime foundAt;

    @Column(nullable = false)
    private OffsetDateTime matchedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "matching_attempt_candidates", joinColumns = @JoinColumn(name = "attempt_id"))
    @OrderColumn(name = "position")
    @Column(name = "post_id", nullable = false)
    private List<Long> candidatePostIds = new ArrayList<>();

    /** 재실행용 입력. 보관 기간(inputExpiresAt)이 지나면 비워진다. */
    @Column(columnDefinition = "text")
    private String description;

    @Column(precision = 6, scale = 2)
    private BigDecimal locationX;

    @Column(precision = 6, scale = 2)
    private BigDecimal locationY;

    /** 습득 시도에서 개인정보를 가린 사진. 원본은 보관하지 않는다. */
    @OneToOne(fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    private PostImage image;

    private OffsetDateTime inputExpiresAt;

    private MatchingAttempt(Long userId, PostType kind, String title, String zoneLabel, OffsetDateTime matchedAt,
                            List<Long> candidatePostIds) {
        this.userId = userId;
        this.kind = kind;
        this.title = title;
        this.zoneLabel = zoneLabel;
        this.matchedAt = matchedAt;
        this.candidatePostIds = new ArrayList<>(candidatePostIds);
    }

    public static MatchingAttempt lost(Long userId, String title, String zoneLabel, OffsetDateTime lastSeenAt,
                                       OffsetDateTime noticedMissingAt, OffsetDateTime matchedAt,
                                       List<Long> candidatePostIds) {
        MatchingAttempt attempt = new MatchingAttempt(userId, PostType.LOST, title, zoneLabel, matchedAt,
                candidatePostIds);
        attempt.lastSeenAt = lastSeenAt;
        attempt.noticedMissingAt = noticedMissingAt;
        return attempt;
    }

    public static MatchingAttempt found(Long userId, String title, String zoneLabel, OffsetDateTime foundAt,
                                        OffsetDateTime matchedAt, List<Long> candidatePostIds) {
        MatchingAttempt attempt = new MatchingAttempt(userId, PostType.FOUND, title, zoneLabel, matchedAt,
                candidatePostIds);
        attempt.foundAt = foundAt;
        return attempt;
    }

    /** 재실행에 쓸 입력을 expiresAt까지 보관한다. 사진은 습득 시도에서만 있다. */
    public void storeInput(String description, BigDecimal locationX, BigDecimal locationY, PostImage maskedImage,
                           OffsetDateTime expiresAt) {
        this.description = description;
        this.locationX = locationX;
        this.locationY = locationY;
        this.image = maskedImage;
        this.inputExpiresAt = expiresAt;
    }

    /** 보관한 입력을 모두 지운다. 사진은 고아 삭제로 함께 지워진다. */
    public void clearInput() {
        description = null;
        locationX = null;
        locationY = null;
        image = null;
        inputExpiresAt = null;
    }

    public boolean hasInput(OffsetDateTime now) {
        return inputExpiresAt != null && inputExpiresAt.isAfter(now);
    }

    public void refresh(List<Long> candidatePostIds, OffsetDateTime matchedAt) {
        this.candidatePostIds.clear();
        this.candidatePostIds.addAll(candidatePostIds);
        this.matchedAt = matchedAt;
    }
}
