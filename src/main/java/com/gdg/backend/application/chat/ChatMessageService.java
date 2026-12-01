package com.gdg.backend.application.chat;

import com.gdg.backend.application.NotFoundException;
import com.gdg.backend.application.chat.dto.ChatMessageView;
import com.gdg.backend.domain.chat.ChatMessage;
import com.gdg.backend.domain.chat.ChatMessageRepository;
import com.gdg.backend.domain.chat.ChatRoom;
import com.gdg.backend.domain.chat.ChatRoomRepository;
import java.util.List;
import com.gdg.backend.domain.chat.ChatImage;
import com.gdg.backend.domain.chat.ChatImageRepository;
import com.gdg.backend.domain.DomainException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChatMessageService {

    private final ChatRoomRepository rooms;
    private final ChatMessageRepository messages;
    private final ChatImageRepository images;
    private final ApplicationEventPublisher events;

    public ChatRoom requireParticipant(Long roomId, Long userId) {
        return rooms.findById(roomId)
                .filter(room -> userId.equals(room.getAuthor().getUserId()) || userId.equals(room.getRequester().getUserId()))
                .orElseThrow(() -> new NotFoundException("채팅방을 찾을 수 없습니다."));
    }

    @Transactional
    public Long uploadImage(Long roomId, Long userId, byte[] data) {
        ChatRoom room = requireParticipant(roomId, userId);
        return images.save(new ChatImage(room, data)).getId();
    }

    @Transactional(readOnly = true)
    public ChatImage image(Long roomId, Long userId, Long imageId) {
        ChatRoom room = requireParticipant(roomId, userId);
        return images.findByIdAndRoom(imageId, room)
                .orElseThrow(() -> new NotFoundException("이미지를 찾을 수 없습니다."));
    }

    @Transactional
    public ChatMessageView send(Long roomId, Long userId, String messageType, String content, String imageUrl) {
        ChatRoom room = requireParticipant(roomId, userId);
        ChatMessage message = new ChatMessage(room, userId, content, imageUrl);
        if (!message.getMessageType().apiValue().equals(messageType)) {
            throw new DomainException("메시지 유형과 내용이 일치하지 않습니다.");
        }
        ChatMessage saved = messages.save(message);
        ChatMessageView view = new ChatMessageView(saved);
        events.publishEvent(view);
        return view;
    }

    @Transactional(readOnly = true)
    public List<ChatMessageView> history(Long roomId, Long userId) {
        ChatRoom room = requireParticipant(roomId, userId);
        return messages.findByRoomOrderByIdAsc(room).stream().map(ChatMessageView::new).toList();
    }
}
