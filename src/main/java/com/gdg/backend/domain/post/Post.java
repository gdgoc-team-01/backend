package com.gdg.backend.domain.post;

import com.gdg.backend.domain.common.BaseEntity;
import com.gdg.backend.domain.DomainException;
import jakarta.persistence.Column;
import jakarta.persistence.CascadeType;
import jakarta.persistence.FetchType;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "posts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Post extends BaseEntity {

    public static final int MAX_ITEM_NAME_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // AI 서버가 SQL로 읽는 컬럼 이름(post_type)과 맞춘다. 기본 이름 변환으로는 type이 된다.
    @Enumerated(EnumType.STRING)
    @Column(name = "post_type", nullable = false)
    private PostType type;

    @Column(nullable = false)
    private String itemName;

    @Column(columnDefinition = "text")
    private String description;

    // 기본 이름 변환은 locationx가 되므로, AI 서버가 SQL로 읽는 location_x/location_y로 명시한다.
    @Column(name = "location_x", precision = 6, scale = 2)
    private BigDecimal locationX;

    @Column(name = "location_y", precision = 6, scale = 2)
    private BigDecimal locationY;

    private OffsetDateTime lastSeenAt;

    private OffsetDateTime noticedMissingAt;

    private OffsetDateTime foundAt;

    @Column(columnDefinition = "text")
    private String imageUrl;

    private String zoneLabel;
    private Long authorId;

    private OffsetDateTime completedAt;

    /** 완료 처리 때 지정한 인계 상대방. 분실글은 찾아준 사용자(finder), 습득글은 돌려받은 사용자(owner). */
    private Long completedWithId;

    @OneToOne(fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    private PostImage image;

    /** AI 서버가 임베딩과 함께 분류한 카테고리. 분류 전에는 OTHER. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, columnDefinition = "varchar(30) not null default 'OTHER'")
    private PostCategory category = PostCategory.OTHER;

    /** AI 서버는 OPEN 게시글만 매칭 후보로 조회한다. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, columnDefinition = "varchar(20) not null default 'OPEN'")
    private PostStatus status = PostStatus.OPEN;

    /** 같은 카테고리의 반대 유형 글 작성자에게 새 글 알림을 보낸 시각. 아직 보내지 않았으면 null. */
    private OffsetDateTime matchNotifiedAt;

    public void assignCategory(PostCategory category) {
        this.category = category == null ? PostCategory.OTHER : category;
    }

    /** 새 글 알림을 보냈다고 표시한다. 이미 보낸 글이면 false를 돌려주므로 수정으로 다시 분류돼도 두 번 보내지 않는다. */
    public boolean markMatchNotified(OffsetDateTime at) {
        if (matchNotifiedAt != null) {
            return false;
        }
        matchNotifiedAt = at;
        return true;
    }

    public Post(Long authorId, PostType type) {
        this.authorId = authorId;
        this.type = type;
    }

    public void edit(String title, String zone, BigDecimal locationX, BigDecimal locationY, String description,
                     OffsetDateTime lastSeenAt, OffsetDateTime noticedMissingAt, OffsetDateTime foundAt,
                     PostImage upload) {
        if (isCompleted()) {
            throw new DomainException("완료된 게시글은 수정할 수 없습니다.");
        }
        if (zone != null && zone.isBlank()) {
            zone = null;
        }
        if (zone != null && !zone.matches("zone[1-5]")) {
            throw new DomainException("구역은 zone1부터 zone5까지 선택할 수 있습니다.");
        }
        if (upload != null) {
            image = upload;
            imageUrl = null;
        }
        zoneLabel = zone;
        update(title, description, locationX, locationY, lastSeenAt, noticedMissingAt, foundAt, imageUrl);
    }

    public Post(PostType type, String itemName, String description,
            BigDecimal locationX, BigDecimal locationY, OffsetDateTime lastSeenAt,
            OffsetDateTime noticedMissingAt, OffsetDateTime foundAt, String imageUrl) {
        validate(type, itemName, description, locationX, locationY, lastSeenAt, noticedMissingAt, imageUrl);

        this.type = type;
        this.itemName = itemName;
        this.description = description;
        this.locationX = roundCoordinate(locationX);
        this.locationY = roundCoordinate(locationY);
        this.lastSeenAt = lastSeenAt;
        this.noticedMissingAt = noticedMissingAt;
        this.foundAt = foundAt;
        this.imageUrl = imageUrl;
    }

    public void update(String itemName, String description,
            BigDecimal locationX, BigDecimal locationY, OffsetDateTime lastSeenAt,
            OffsetDateTime noticedMissingAt, OffsetDateTime foundAt, String imageUrl) {
        validate(type, itemName, description, locationX, locationY, lastSeenAt, noticedMissingAt, imageUrl);

        this.itemName = itemName;
        this.description = description;
        this.locationX = roundCoordinate(locationX);
        this.locationY = roundCoordinate(locationY);
        this.lastSeenAt = lastSeenAt;
        this.noticedMissingAt = noticedMissingAt;
        this.foundAt = foundAt;
        this.imageUrl = imageUrl;
    }

    public boolean isCompleted() {
        return status == PostStatus.RESOLVED;
    }

    /** 이미 완료된 글에는 아무 일도 하지 않는다(멱등). */
    public void complete(Long counterpartId, OffsetDateTime at) {
        if (isCompleted()) {
            return;
        }
        status = PostStatus.RESOLVED;
        completedAt = at;
        completedWithId = counterpartId;
    }

    /** AI 서버가 item_name을 공백 제거 후 1~100자로 제한하므로(코드포인트 기준) 같은 기준으로 맞춘다. */
    public static void requireValidItemName(String itemName) {
        if (itemName == null || itemName.isBlank()) {
            throw new DomainException("물건 이름을 입력해주세요.");
        }
        String stripped = itemName.strip();
        if (stripped.codePointCount(0, stripped.length()) > MAX_ITEM_NAME_LENGTH) {
            throw new DomainException("물건 이름은 " + MAX_ITEM_NAME_LENGTH + "자 이내여야 합니다.");
        }
    }

    private static BigDecimal roundCoordinate(BigDecimal coordinate) {
        return coordinate == null ? null : coordinate.setScale(2, RoundingMode.HALF_UP);
    }

    private void validate(PostType type, String itemName, String description,
            BigDecimal locationX, BigDecimal locationY, OffsetDateTime lastSeenAt,
            OffsetDateTime noticedMissingAt, String imageUrl) {
        requireValidItemName(itemName);

        if ((locationX == null) != (locationY == null)) {
            throw new DomainException("지도 좌표 X와 Y를 함께 입력해주세요.");
        }
        if (locationX != null && locationY != null && (locationX.signum() < 0 || locationX.compareTo(BigDecimal.valueOf(1252)) > 0
                || locationY.signum() < 0 || locationY.compareTo(BigDecimal.valueOf(1298)) > 0)) {
            throw new DomainException("지도 좌표 범위를 확인해주세요.");
        }

        if (type == PostType.LOST) {
            if (description == null || description.isBlank()) {
                throw new DomainException("분실물 설명을 입력해주세요.");
            }
            if ((lastSeenAt == null) != (noticedMissingAt == null)) {
                throw new DomainException("마지막 확인 시각과 분실 인지 시각을 함께 입력해주세요.");
            }
            if (lastSeenAt != null && lastSeenAt.isAfter(noticedMissingAt)) {
                throw new DomainException("마지막 확인 시각은 분실 인지 시각보다 늦을 수 없습니다.");
            }
        }

        if (type == PostType.FOUND && image == null && (imageUrl == null || imageUrl.isBlank())) {
            throw new DomainException("습득 이미지 URL을 입력해주세요.");
        }
    }
}
