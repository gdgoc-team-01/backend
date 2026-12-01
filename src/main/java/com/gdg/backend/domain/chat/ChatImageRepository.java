package com.gdg.backend.domain.chat;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatImageRepository extends JpaRepository<ChatImage, Long> {
    Optional<ChatImage> findByIdAndRoom(Long id, ChatRoom room);
}
