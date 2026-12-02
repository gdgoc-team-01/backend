package com.gdg.backend.application.post;

import com.gdg.backend.infra.outbox.EmbeddingOutbox;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.infra.ai.AiServerClient;
import com.gdg.backend.infra.ai.dto.AiEmbeddingResponse;
import com.gdg.backend.infra.ai.dto.LostEmbedRequest;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@ConditionalOnProperty(prefix = "ai.server", name = "base-url")
public class EmbeddingEventListener {

    private final EmbeddingOutboxHandler embeddingOutboxHandler;
    private final EmbeddingResultRecorder recorder;
    private final AiServerClient aiClient;
    private final RestClient imageClient;

    public EmbeddingEventListener(EmbeddingOutboxHandler embeddingOutboxHandler,
                                  EmbeddingResultRecorder recorder, AiServerClient aiClient) {
        this.embeddingOutboxHandler = embeddingOutboxHandler;
        this.recorder = recorder;
        this.aiClient = aiClient;

        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(30));

        this.imageClient = RestClient.builder().requestFactory(factory).build();
    }

    @Async("embeddingExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEmbeddingRequested(EmbeddingRequested event) {
        embeddingOutboxHandler.find(event.outboxId()).ifPresent(this::process);
    }

    private void process(EmbeddingOutbox task) {
        Post post = embeddingOutboxHandler.findPost(task.getPostId());
        AiEmbeddingResponse response = post.getType() == PostType.LOST ? embedText(post) : embedImage(post);
        recorder.record(task.getId(), post.getId(), response);
    }

    private AiEmbeddingResponse embedText(Post post) {
        return aiClient.embedLost(new LostEmbedRequest(post.getItemName(), post.getDescription()));
    }

    private AiEmbeddingResponse embedImage(Post post) {
        if (post.getImage() != null) {
            return sendImage(post.getImage().getData(), MediaType.parseMediaType(post.getImage().getMediaType()));
        }
        URI uri = URI.create(post.getImageUrl());
        var response = imageClient.get().uri(uri).retrieve().toEntity(byte[].class);
        return sendImage(response.getBody(), response.getHeaders().getContentType());
    }

    private AiEmbeddingResponse sendImage(byte[] bytes, MediaType contentType) {
        var image = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "image";
            }
        };
        return aiClient.embedFound(image, contentType);
    }
}
