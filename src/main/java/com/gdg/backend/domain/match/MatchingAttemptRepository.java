package com.gdg.backend.domain.match;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchingAttemptRepository extends JpaRepository<MatchingAttempt, Long> {

    List<MatchingAttempt> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);
}
