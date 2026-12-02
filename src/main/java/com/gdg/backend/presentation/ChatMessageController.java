package com.gdg.backend.presentation;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.application.chat.ChatMessageService;
import com.gdg.backend.application.chat.dto.ChatMessageView;
import com.gdg.backend.config.SwaggerConfiguration;
import com.gdg.backend.presentation.dto.SendChatMessageRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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

@RestController
@RequestMapping("/api/chatrooms/{roomId}")
@RequiredArgsConstructor
@Tag(name = "Chat Messages", description = "채팅 메시지 및 이미지 API")
@SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH)
class ChatMessageController {

    private final LoginService accounts;
    private final ChatMessageService messages;

    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "채팅 이미지 업로드")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "업로드 성공"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "404", description = "채팅방을 찾을 수 없음")
    })
    Map<String, String> upload(@PathVariable Long roomId, @AuthenticationPrincipal OidcUser user,
                               @RequestParam("image") MultipartFile image) throws IOException {
        Long id = messages.uploadImage(roomId, accounts.getUser(user.getSubject()).getId(), image.getBytes());
        return Map.of("imageUrl", "/api/chatrooms/" + roomId + "/images/" + id);
    }

    @GetMapping("/images/{imageId}")
    @Operation(summary = "채팅 이미지 조회")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "이미지 조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "404", description = "이미지를 찾을 수 없음")
    })
    ResponseEntity<byte[]> image(@PathVariable Long roomId, @PathVariable Long imageId,
                                 @AuthenticationPrincipal OidcUser user) {
        ChatImage image = messages.image(roomId, accounts.getUser(user.getSubject()).getId(), imageId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.getMediaType()))
                .header("X-Content-Type-Options", "nosniff").body(image.getData());
    }

    @PostMapping("/messages")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "채팅 메시지 전송")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "전송 성공"),
            @ApiResponse(responseCode = "400", description = "잘못된 요청"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "404", description = "채팅방을 찾을 수 없음")
    })
    ChatMessageView send(@PathVariable Long roomId, @AuthenticationPrincipal OidcUser user,
                         @RequestBody SendChatMessageRequest request) {
        return messages.send(roomId, accounts.getUser(user.getSubject()).getId(),
                request.getMessageType(), request.getContent(), request.getImageUrl());
    }

    @GetMapping("/messages")
    @Operation(summary = "채팅 메시지 내역 조회")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "404", description = "채팅방을 찾을 수 없음")
    })
    List<ChatMessageView> history(@PathVariable Long roomId, @AuthenticationPrincipal OidcUser user) {
        return messages.history(roomId, accounts.getUser(user.getSubject()).getId());
    }
}
