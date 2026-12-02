package com.gdg.backend.domain.post;

import com.gdg.backend.domain.DomainException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class PostTest {

    @Test
    void lostPostCanOmitLocationAndTimes() {
        // Given
        Post post = new Post(1L, PostType.LOST);

        // When
        post.edit("지갑", null, null, null, "검은 가죽 지갑", null, null, null, null);

        // Then
        assertNull(post.getZoneLabel());
        assertNull(post.getLocationX());
        assertNull(post.getLocationY());
        assertNull(post.getLastSeenAt());
        assertNull(post.getNoticedMissingAt());
    }

    @Test
    void invalidZoneIsRejectedEvenWithoutTimes() {
        // Given
        Post post = new Post(1L, PostType.LOST);

        // When / Then
        assertThrows(DomainException.class,
                () -> post.edit("지갑", "zone6", null, null, "검은 가죽 지갑", null, null, null, null));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void lostTimesMustBeSuppliedTogether(boolean onlyLastSeen) {
        // Given
        Post post = new Post(1L, PostType.LOST);
        OffsetDateTime time = OffsetDateTime.parse("2026-11-19T03:00:00Z");

        // When / Then
        assertThrows(DomainException.class, () -> post.edit("지갑", null, null, null, "검은 가죽 지갑",
                onlyLastSeen ? time : null, onlyLastSeen ? null : time, null, null));
    }

    @Test
    void lostTimesMustRemainInChronologicalOrder() {
        // Given
        Post post = new Post(1L, PostType.LOST);
        OffsetDateTime time = OffsetDateTime.parse("2026-11-19T03:00:00Z");

        // When / Then
        assertThrows(DomainException.class,
                () -> post.edit("지갑", null, null, null, "검은 가죽 지갑", time.plusHours(1), time, null, null));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void coordinatesMustBeSuppliedTogether(boolean onlyX) {
        // Given
        BigDecimal x = onlyX ? BigDecimal.ONE : null;
        BigDecimal y = onlyX ? null : BigDecimal.ONE;

        // When / Then
        assertThrows(DomainException.class,
                () -> new Post(1L, PostType.LOST).edit("지갑", null, x, y, "검은 가죽 지갑", null, null, null, null));
    }

    @Test
    void requiredPostContentRemainsRequiredWithoutMetadata() {
        // Given
        Post lost = new Post(1L, PostType.LOST);
        Post found = new Post(2L, PostType.FOUND);

        // When / Then
        assertThrows(DomainException.class,
                () -> lost.edit("", null, null, null, "검은 가죽 지갑", null, null, null, null));
        assertThrows(DomainException.class,
                () -> lost.edit("지갑", null, null, null, null, null, null, null, null));
        assertThrows(DomainException.class,
                () -> found.edit("지갑", null, null, null, null, null, null, null, null));
    }
}
