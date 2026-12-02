package com.gdg.backend.domain.post;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface PostRepository extends JpaRepository<Post, Long> {

    @Query("""
            select p from Post p where (:type is null or p.type = :type)
            and (:zone is null or p.zoneLabel = :zone)
            and (:status is null or p.status = :status)
            """)
    List<Post> search(PostType type, String zone, PostStatus status, Sort sort);

    List<Post> findByAuthorId(Long authorId, Sort sort);

    /** 되찾은 물건: 내가 올린 완료된 분실글, 또는 내가 주인으로 지정된 완료된 습득글. */
    @Query("""
            select p from Post p where p.status = com.gdg.backend.domain.post.PostStatus.RESOLVED
            and ((p.type = com.gdg.backend.domain.post.PostType.LOST and p.authorId = :userId)
              or (p.type = com.gdg.backend.domain.post.PostType.FOUND and p.completedWithId = :userId))
            """)
    List<Post> findRecovered(Long userId, Sort sort);

    /** 돌려준 물건: 내가 올린 완료된 습득글, 또는 내가 찾아준 사람으로 지정된 완료된 분실글. */
    @Query("""
            select p from Post p where p.status = com.gdg.backend.domain.post.PostStatus.RESOLVED
            and ((p.type = com.gdg.backend.domain.post.PostType.FOUND and p.authorId = :userId)
              or (p.type = com.gdg.backend.domain.post.PostType.LOST and p.completedWithId = :userId))
            """)
    List<Post> findReturned(Long userId, Sort sort);

    /**
     * 새 글과 같은 카테고리의 열린 반대 유형 글을 쓴 사용자. 같은 사용자의 글이 여러 개여도 한 번만 나온다.
     * OTHER도 같은 값으로만 비교하므로 OTHER 글은 OTHER 글과만 연결된다.
     */
    @Query("""
            select distinct p.authorId from Post p
            where p.type = :type and p.category = :category and p.status = com.gdg.backend.domain.post.PostStatus.OPEN
            and p.authorId is not null and p.authorId <> :excludedAuthorId
            """)
    List<Long> findMatchingAuthorIds(PostType type, PostCategory category, Long excludedAuthorId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Post> findLockedById(Long id);

    Optional<EditAccess> findEditAccessById(Long id);

    interface EditAccess {
        Long getAuthorId();
        PostType getType();
        PostStatus getStatus();
    }

    @EntityGraph(attributePaths = "image")
    Optional<Post> findWithImageById(Long id);
}
