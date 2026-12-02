package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;

import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostCategory;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostStatus;
import com.gdg.backend.domain.post.PostType;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** AI 서버가 SQL로 직접 읽는 posts 컬럼이 그대로 존재하는지 확인한다. */
@SpringBootTest
@ActiveProfiles("local")
class PostSchemaContractTest {

    @Autowired PostRepository posts;
    @Autowired EntityManager entityManager;

    @Test
    void newPostsStartOpenWithOtherCategory() {
        Post saved = posts.save(lostPost());

        Post reloaded = posts.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(PostStatus.OPEN);
        assertThat(reloaded.getCategory()).isEqualTo(PostCategory.OTHER);
    }

    @Test
    void assignedCategoryIsPersisted() {
        Post saved = posts.save(lostPost());
        saved.assignCategory(PostCategory.WALLET);
        posts.save(saved);

        assertThat(posts.findById(saved.getId()).orElseThrow().getCategory()).isEqualTo(PostCategory.WALLET);
    }

    @Test
    void postsTableHasTheColumnsTheAiServerReads() {
        Post saved = posts.save(lostPost());

        Object[] row = (Object[]) entityManager.createNativeQuery("""
                        select post_type, item_name, description, location_x, location_y,
                               last_seen_at, noticed_missing_at, found_at, category, status, created_at
                          from posts where id = :id
                        """)
                .setParameter("id", saved.getId()).getSingleResult();

        assertThat(row[0]).isEqualTo("LOST");
        assertThat(row[1]).isEqualTo("검정 지갑");
        assertThat(row[2]).isEqualTo("검정색 카드지갑");
        assertThat(((Number) row[3]).doubleValue()).isEqualTo(100.0);
        assertThat(((Number) row[4]).doubleValue()).isEqualTo(200.0);
        assertThat(row[5]).isNotNull();
        assertThat(row[6]).isNotNull();
        assertThat(row[7]).isNull();
        assertThat(row[8]).isEqualTo("OTHER");
        assertThat(row[9]).isEqualTo("OPEN");
        assertThat(row[10]).isNotNull();
    }

    private Post lostPost() {
        return new Post(PostType.LOST, "검정 지갑", "검정색 카드지갑", new BigDecimal("100"), new BigDecimal("200"),
                OffsetDateTime.parse("2026-11-19T03:00:00Z"), OffsetDateTime.parse("2026-11-19T04:00:00Z"),
                null, null);
    }
}
