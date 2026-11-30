package com.gdg.backend.domain.chat;

import java.util.Optional;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    @Query("select m from ChatMessage m where m.room = :room order by m.id desc limit 1")
    Optional<ChatMessage> findLatestInRoom(ChatRoom room);

    List<ChatMessage> findByRoomOrderByIdAsc(ChatRoom room);

    boolean existsByIdAndRoom(Long id, ChatRoom room);

    long countByRoomAndSenderIdAndIdGreaterThan(ChatRoom room, Long senderId, Long lastReadId);
}
