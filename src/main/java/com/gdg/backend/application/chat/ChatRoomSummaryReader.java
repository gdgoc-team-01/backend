package com.gdg.backend.application.chat;

import com.gdg.backend.application.chat.dto.ChatRoomSummary;
import com.gdg.backend.domain.User;
import com.gdg.backend.domain.chat.ChatMessage;
import com.gdg.backend.domain.chat.ChatMessageRepository;
import com.gdg.backend.domain.chat.ChatRoom;
import com.gdg.backend.domain.post.Post;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ChatRoomSummaryReader {

    private final ChatMessageRepository messages;

    ChatRoomSummary read(ChatRoom room, Post post, User otherUser, Long viewerId) {
        var latest = messages.findLatestInRoom(room);
        Long readId = room.participant(viewerId).getLastReadMessageId();
        Long otherId = room.getAuthor().getUserId().equals(viewerId)
                ? room.getRequester().getUserId() : room.getAuthor().getUserId();
        long unread = latest.isEmpty() ? 0 : messages.countByRoomAndSenderIdAndIdGreaterThan(
                room, otherId, readId == null ? 0L : readId);
        return new ChatRoomSummary(room.getId().toString(), room.getPostId().toString(),
                post == null ? null : post.getType().name().toLowerCase(Locale.ROOT),
                otherUser == null ? null : otherUser.getId().toString(),
                otherUser == null ? "탈퇴한 사용자" : otherUser.getNickname(),
                post == null ? "삭제된 게시글" : post.getItemName(),
                latest.map(message -> message.getContent() == null ? "사진" : message.getContent()).orElse(""),
                latest.map(ChatMessage::getCreatedAt).orElse(room.getCreatedAt()).toInstant(), unread);
    }
}
