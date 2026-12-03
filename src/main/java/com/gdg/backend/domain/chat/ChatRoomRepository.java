package com.gdg.backend.domain.chat;

import com.gdg.backend.domain.User;
import com.gdg.backend.domain.post.Post;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {

    interface RoomDetails {
        ChatRoom getRoom();
        Post getPost();
        User getOtherUser();
    }

    @Query("""
            select r as room, p as post, u as otherUser from ChatRoom r
            left join Post p on p.id = r.postId
            left join User u on u.id = case when r.author.userId = :userId
                then r.requester.userId else r.author.userId end
            where r.author.userId = :userId or r.requester.userId = :userId
            order by r.id desc
            """)
    List<RoomDetails> findRoomsForUser(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from ChatRoom r where r.id = :roomId
            and (r.author.userId = :userId or r.requester.userId = :userId)
            """)
    Optional<ChatRoom> findForReadUpdate(Long roomId, Long userId);

    Optional<ChatRoom> findByPostIdAndRequester_UserId(Long postId, Long requesterId);

    boolean existsByPostIdAndRequester_UserId(Long postId, Long requesterId);
}
