package com.gdg.backend.infra.embedding;

import com.gdg.backend.application.post.PostEmbeddingStore;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * AI 서버가 SQL로 직접 조회하는 post_embeddings(post_id UNIQUE, embedding vector(768))에 저장한다.
 * pgvector가 필요하므로 PostgreSQL에서만 동작한다. 테이블은 db/post-embeddings.sql이 만든다.
 */
@Component
@ConditionalOnProperty(prefix = "ai.server", name = "base-url")
public class PgVectorPostEmbeddingStore implements PostEmbeddingStore {

    public static final int DIMENSIONS = 768;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public void save(Long postId, List<Double> embedding) {
        String vector = toVectorText(embedding);
        entityManager.createNativeQuery("""
                        insert into post_embeddings (post_id, embedding)
                        values (:postId, cast(:embedding as vector))
                        on conflict (post_id) do update set embedding = excluded.embedding
                        """)
                .setParameter("postId", postId)
                .setParameter("embedding", vector)
                .executeUpdate();
    }

    /** pgvector 텍스트 형식("[0.1,0.2,...]")으로 바꾼다. 차원이 다르거나 유한하지 않은 값이 있으면 거절한다. */
    public static String toVectorText(List<Double> embedding) {
        if (embedding == null || embedding.size() != DIMENSIONS) {
            throw new IllegalArgumentException("임베딩은 " + DIMENSIONS + "차원이어야 합니다.");
        }
        for (Double value : embedding) {
            if (value == null || !Double.isFinite(value)) {
                throw new IllegalArgumentException("임베딩에 올바르지 않은 값이 있습니다.");
            }
        }
        return embedding.stream().map(String::valueOf).collect(Collectors.joining(",", "[", "]"));
    }
}
