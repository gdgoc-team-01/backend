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
            """)
    List<Post> search(PostType type, String zone, Sort sort);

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

    @EntityGraph(attributePaths = "image")
    Optional<Post> findWithImageById(Long id);
}
