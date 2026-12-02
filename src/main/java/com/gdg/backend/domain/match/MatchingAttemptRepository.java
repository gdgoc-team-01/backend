package com.gdg.backend.domain.match;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface MatchingAttemptRepository extends JpaRepository<MatchingAttempt, Long> {

    List<MatchingAttempt> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    /** 재실행·삭제처럼 보관한 사진까지 필요한 경우. 본인의 시도만 찾는다. */
    @EntityGraph(attributePaths = "image")
    Optional<MatchingAttempt> findWithImageByIdAndUserId(Long id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<MatchingAttempt> findLockedByIdAndUserId(Long id, Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<MatchingAttempt> findByInputExpiresAtBefore(OffsetDateTime time);
}
