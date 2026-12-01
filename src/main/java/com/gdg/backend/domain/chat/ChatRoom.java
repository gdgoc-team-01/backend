package com.gdg.backend.domain.chat;

import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.common.BaseEntity;
import com.gdg.backend.domain.post.Post;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "chat_rooms", uniqueConstraints = @UniqueConstraint(columnNames = {"post_id", "requester_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatRoom extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Embedded
    @AttributeOverride(name = "userId", column = @Column(name = "author_id", nullable = false, updatable = false))
    @AttributeOverride(name = "lastReadMessageId", column = @Column(name = "author_last_read_message_id"))
    private ChatParticipant author;

    @Embedded
    @AttributeOverride(name = "userId", column = @Column(name = "requester_id", nullable = false, updatable = false))
    @AttributeOverride(name = "lastReadMessageId", column = @Column(name = "requester_last_read_message_id"))
    private ChatParticipant requester;

    public ChatParticipant participant(Long userId) {
        if (author.getUserId().equals(userId)) {
            return author;
        }
        if (requester.getUserId().equals(userId)) {
            return requester;
        }
        throw new DomainException("채팅방 참여자가 아닙니다.");
    }

    public ChatRoom(Post post, Long requesterId) {
        postId = Objects.requireNonNull(post.getId(), "postId");
        author = new ChatParticipant(post.getAuthorId());
        requester = new ChatParticipant(requesterId);

        if (requesterId.equals(author.getUserId())) {
            throw new DomainException("본인 게시글에는 채팅을 시작할 수 없습니다.");
        }
    }
}
