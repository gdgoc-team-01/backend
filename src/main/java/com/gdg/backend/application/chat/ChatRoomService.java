package com.gdg.backend.application.chat;

import com.gdg.backend.application.NotFoundException;
import com.gdg.backend.application.chat.dto.OpenChatRoomResult;
import com.gdg.backend.application.chat.dto.ChatRoomSummary;
import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.chat.ChatRoom;
import com.gdg.backend.domain.chat.ChatRoomRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostRepository;

import java.util.Optional;
import com.gdg.backend.application.chat.dto.ReadChatRoomResult;
import com.gdg.backend.domain.chat.ChatMessage;
import java.util.List;
import java.util.Comparator;
import com.gdg.backend.domain.chat.ChatMessageRepository;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ChatRoomService {

    private final PostRepository posts;
    private final ChatRoomRepository rooms;
    private final UserRepository users;
    private final ChatRoomSummaryReader summaryReader;

    private final ChatMessageRepository messages;

    @Transactional(readOnly = true)
    public List<ChatRoomSummary> listRooms(Long userId) {
        return rooms.findRoomsForUser(userId).stream()
                .map(details -> summaryReader.read(details.getRoom(), details.getPost(), details.getOtherUser(), userId))
                .sorted(Comparator.comparing(ChatRoomSummary::getUpdatedAt).reversed())
                .toList();
    }

    @Transactional
    public ReadChatRoomResult markRead(Long roomId, Long userId, Long messageId) {
        ChatRoom room = rooms.findForReadUpdate(roomId, userId)
                .orElseThrow(() -> new NotFoundException("채팅방을 찾을 수 없습니다."));
        if (messageId == null) {
            messageId = messages.findLatestInRoom(room).map(ChatMessage::getId).orElse(null);
        } else if (!messages.existsByIdAndRoom(messageId, room)) {
            throw new NotFoundException("해당 채팅방에서 메시지를 찾을 수 없습니다.");
        }
        var participant = room.participant(userId);
        if (messageId != null) {
            participant.markReadThrough(messageId);
        }
        Long otherId = room.getAuthor().getUserId().equals(userId)
                ? room.getRequester().getUserId() : room.getAuthor().getUserId();
        Long lastRead = participant.getLastReadMessageId();
        long unread = messages.countByRoomAndSenderIdAndIdGreaterThan(room, otherId, lastRead == null ? 0L : lastRead);
        return new ReadChatRoomResult(roomId.toString(), unread);
    }

    @Transactional
    public OpenChatRoomResult openChatRoom(Long postId, Long requesterId) {
        Post post = posts.findForChatById(postId)
                .orElseThrow(() -> new NotFoundException("게시글을 찾을 수 없습니다."));

        Long authorId = post.getAuthorId();
        User author = users.findById(authorId)
                .orElseThrow(() -> new NotFoundException("게시글 작성자를 찾을 수 없습니다."));

        OpenedChatRoom opened = createChatRoom(post, requesterId);
        ChatRoomSummary summary = summaryReader.read(opened.getRoom(), post, author, requesterId);
        return new OpenChatRoomResult(summary, opened.isCreated());
    }

    private OpenedChatRoom createChatRoom(Post post, Long requesterId) {
        Optional<ChatRoom> existingRoom =
                rooms.findByPostIdAndRequester_UserId(post.getId(), requesterId);

        if (existingRoom.isPresent()) {
            return new OpenedChatRoom(existingRoom.orElseThrow(), false);
        }

        ChatRoom room = rooms.saveAndFlush(new ChatRoom(post, requesterId));
        return new OpenedChatRoom(room, true);
    }
}
