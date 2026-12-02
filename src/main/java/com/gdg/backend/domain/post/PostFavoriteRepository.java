package com.gdg.backend.domain.post;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface PostFavoriteRepository extends JpaRepository<PostFavorite, Long> {

    boolean existsByUserIdAndPostId(Long userId, Long postId);

    @Transactional
    @Modifying
    @Query("delete from PostFavorite f where f.userId = :userId and f.post.id = :postId")
    int remove(Long userId, Long postId);

    @Query("select f.post from PostFavorite f where f.userId = :userId order by f.createdAt desc, f.id desc")
    List<Post> findPosts(Long userId);
}
