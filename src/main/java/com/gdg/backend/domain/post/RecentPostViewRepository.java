package com.gdg.backend.domain.post;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface RecentPostViewRepository extends JpaRepository<RecentPostView, Long> {

    Optional<RecentPostView> findByUserIdAndPostId(Long userId, Long postId);

    List<RecentPostView> findByUserIdOrderByViewedAtDescIdDesc(Long userId);

    @Query("""
            select r.post from RecentPostView r where r.userId = :userId and r.viewedAt >= :since
            order by r.viewedAt desc, r.id desc
            """)
    List<Post> findPosts(Long userId, OffsetDateTime since);

    @Transactional
    @Modifying
    @Query("delete from RecentPostView r where r.viewedAt < :before")
    int purgeBefore(OffsetDateTime before);
}
