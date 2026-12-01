package com.gdg.backend.presentation;

import com.gdg.backend.application.chat.dto.ChatMessageView;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
class ChatMessageStreams {

    private final ConcurrentHashMap<String, Set<SseEmitter>> subscribers = new ConcurrentHashMap<>();

    SseEmitter subscribe(String roomId) throws IOException {
        SseEmitter stream = new SseEmitter(300_000L);
        Runnable remove = () -> subscribers.computeIfPresent(roomId, (id, streams) -> {
            streams.remove(stream);
            return streams.isEmpty() ? null : streams;
        });
        stream.onCompletion(remove);
        stream.onTimeout(remove);
        stream.onError(error -> remove.run());
        subscribers.compute(roomId, (id, streams) -> {
            if (streams == null) {
                streams = ConcurrentHashMap.newKeySet();
            }
            streams.add(stream);
            return streams;
        });
        try {
            stream.send(SseEmitter.event().name("ready").data(roomId));
        } catch (IOException | IllegalStateException error) {
            remove.run();
            throw error;
        }
        return stream;
    }

    @TransactionalEventListener
    public void onMessage(ChatMessageView message) {
        for (SseEmitter stream : subscribers.getOrDefault(message.getRoomId(), Set.of())) {
            try {
                stream.send(SseEmitter.event().name("message").id(message.getId()).data(message));
            } catch (IOException | IllegalStateException error) {
                stream.completeWithError(error);
            }
        }
    }
}
