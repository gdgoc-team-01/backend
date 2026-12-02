package com.gdg.backend.application.post;

import com.gdg.backend.domain.post.PostCategory;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.infra.ai.dto.AiEmbeddingResponse;
import com.gdg.backend.infra.outbox.EmbeddingOutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 서버의 임베딩 결과를 게시글에 반영한다. 임베딩 저장, 카테고리 갱신, outbox 삭제를 한 트랜잭션으로 처리해서
 * 하나라도 실패하면 모두 되돌리고 outbox를 남긴다.
 */
@Component
@ConditionalOnProperty(prefix = "ai.server", name = "base-url")
@RequiredArgsConstructor
public class EmbeddingResultRecorder {

    private final PostRepository postRepository;
    private final EmbeddingOutboxRepository outboxRepository;
    private final PostEmbeddingStore embeddingStore;
    private final ApplicationEventPublisher events;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long outboxId, Long postId, AiEmbeddingResponse response) {
        postRepository.findLockedById(postId).ifPresent(post -> {
            embeddingStore.save(postId, response.embedding());
            post.assignCategory(PostCategory.fromAi(response.category()));
            // 커밋된 뒤에만 처리되므로 알림이 실패해도 임베딩·카테고리 기록은 되돌려지지 않는다.
            events.publishEvent(new PostCategorized(postId));
        });
        outboxRepository.deleteById(outboxId);
    }
}
