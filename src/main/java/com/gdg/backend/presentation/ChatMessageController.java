package com.gdg.backend.presentation;

import com.gdg.backend.application.GoogleAccountService;
import com.gdg.backend.application.chat.ChatMessageService;
import com.gdg.backend.application.chat.dto.ChatMessageView;
import com.gdg.backend.presentation.dto.SendChatMessageRequest;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import com.gdg.backend.domain.chat.ChatImage;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/chatrooms/{roomId}")
@RequiredArgsConstructor
class ChatMessageController {

    private final GoogleAccountService accounts;
    private final ChatMessageService messages;
    private final ChatMessageStreams streams;

    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, String> upload(@PathVariable Long roomId, @AuthenticationPrincipal OidcUser user,
                               @RequestParam("image") MultipartFile image) throws IOException {
        Long id = messages.uploadImage(roomId, accounts.getUser(user.getSubject()).getId(), image.getBytes());
        return Map.of("imageUrl", "/api/chatrooms/" + roomId + "/images/" + id);
    }

    @GetMapping("/images/{imageId}")
    ResponseEntity<byte[]> image(@PathVariable Long roomId, @PathVariable Long imageId,
                                 @AuthenticationPrincipal OidcUser user) {
        ChatImage image = messages.image(roomId, accounts.getUser(user.getSubject()).getId(), imageId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.getMediaType()))
                .header("X-Content-Type-Options", "nosniff").body(image.getData());
    }

    @PostMapping("/messages")
    @ResponseStatus(HttpStatus.CREATED)
    ChatMessageView send(@PathVariable Long roomId, @AuthenticationPrincipal OidcUser user,
                         @RequestBody SendChatMessageRequest request) {
        return messages.send(roomId, accounts.getUser(user.getSubject()).getId(),
                request.getMessageType(), request.getContent(), request.getImageUrl());
    }

    @GetMapping("/messages")
    List<ChatMessageView> history(@PathVariable Long roomId, @AuthenticationPrincipal OidcUser user) {
        return messages.history(roomId, accounts.getUser(user.getSubject()).getId());
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter subscribe(@PathVariable Long roomId, @AuthenticationPrincipal OidcUser user) throws IOException {
        messages.requireParticipant(roomId, accounts.getUser(user.getSubject()).getId());
        return streams.subscribe(roomId.toString());
    }
}
