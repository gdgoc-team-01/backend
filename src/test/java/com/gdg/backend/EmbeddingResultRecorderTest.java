package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gdg.backend.application.post.EmbeddingResultRecorder;
import com.gdg.backend.application.post.PostEmbeddingStore;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostCategory;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.infra.ai.dto.AiEmbeddingResponse;
import com.gdg.backend.infra.outbox.EmbeddingOutbox;
import com.gdg.backend.infra.outbox.EmbeddingOutboxRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

/** AI 서버 결과(임베딩, 카테고리)를 게시글에 반영하는 흐름. pgvector 대신 가짜 저장소를 쓴다. */
@SpringBootTest(properties = "ai.server.base-url=http://localhost:9")
@ActiveProfiles("local")
class EmbeddingResultRecorderTest {

    @Autowired EmbeddingResultRecorder recorder;
    @Autowired PostRepository posts;
    @Autowired EmbeddingOutboxRepository outbox;
    @Autowired RecordingStore store;

    @BeforeEach
    void reset() {
        store.saved.clear();
        store.failure = null;
    }

    @Test
    void embeddingAndCategoryAreSavedAndOutboxIsRemoved() {
        Post post = posts.save(foundPost());
        Long task = outbox.save(new EmbeddingOutbox(post)).getId();

        recorder.record(task, post.getId(), new AiEmbeddingResponse(vector(), "WALLET"));

        assertThat(store.saved).hasSize(1);
        assertThat(store.saved.getFirst().postId()).isEqualTo(post.getId());
        assertThat(store.saved.getFirst().embedding()).hasSize(768);
        assertThat(posts.findById(post.getId()).orElseThrow().getCategory()).isEqualTo(PostCategory.WALLET);
        assertThat(outbox.findById(task)).isEmpty();
    }

    @Test
    void unknownOrMissingCategoryBecomesOther() {
        Post post = posts.save(foundPost());
        Long first = outbox.save(new EmbeddingOutbox(post)).getId();
        recorder.record(first, post.getId(), new AiEmbeddingResponse(vector(), "WALLET"));

        Long second = outbox.save(new EmbeddingOutbox(post)).getId();
        recorder.record(second, post.getId(), new AiEmbeddingResponse(vector(), null));

        assertThat(posts.findById(post.getId()).orElseThrow().getCategory()).isEqualTo(PostCategory.OTHER);
    }

    @Test
    void deletedPostIsSkippedAndOutboxIsRemoved() {
        Post post = posts.save(foundPost());
        Long task = outbox.save(new EmbeddingOutbox(post)).getId();
        posts.deleteById(post.getId());

        recorder.record(task, post.getId(), new AiEmbeddingResponse(vector(), "WALLET"));

        assertThat(store.saved).isEmpty();
        assertThat(outbox.findById(task)).isEmpty();
    }

    @Test
    void storeFailureRollsEverythingBackAndKeepsOutbox() {
        Post post = posts.save(foundPost());
        Long task = outbox.save(new EmbeddingOutbox(post)).getId();
        store.failure = new IllegalStateException("db down");

        assertThatThrownBy(() -> recorder.record(task, post.getId(), new AiEmbeddingResponse(vector(), "WALLET")))
                .isInstanceOf(IllegalStateException.class);

        assertThat(posts.findById(post.getId()).orElseThrow().getCategory()).isEqualTo(PostCategory.OTHER);
        assertThat(outbox.findById(task)).isPresent();
    }

    private static List<Double> vector() {
        return new ArrayList<>(Collections.nCopies(768, 0.25));
    }

    private Post foundPost() {
        return new Post(PostType.FOUND, "지갑", null, new BigDecimal("100"), new BigDecimal("200"),
                null, null, OffsetDateTime.parse("2026-11-19T05:00:00Z"), "https://example.com/found.png");
    }

    @TestConfiguration
    static class StoreConfiguration {
        @Bean
        @Primary
        RecordingStore recordingStore() {
            return new RecordingStore();
        }
    }

    record Saved(Long postId, List<Double> embedding) {}

    static class RecordingStore implements PostEmbeddingStore {
        final List<Saved> saved = new ArrayList<>();
        RuntimeException failure;

        @Override
        public void save(Long postId, List<Double> embedding) {
            if (failure != null) {
                throw failure;
            }
            saved.add(new Saved(postId, embedding));
        }
    }
}
