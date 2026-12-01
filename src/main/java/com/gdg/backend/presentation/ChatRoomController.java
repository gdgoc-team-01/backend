package com.gdg.backend.presentation;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.application.chat.ChatRoomService;
import com.gdg.backend.application.chat.dto.ChatRoomSummary;
import com.gdg.backend.config.SwaggerConfiguration;
import com.gdg.backend.presentation.dto.OpenChatRoomRequest;
import com.gdg.backend.application.chat.dto.ReadChatRoomResult;
import com.gdg.backend.presentation.dto.ReadChatRoomRequest;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chatrooms")
@RequiredArgsConstructor
@Tag(name = "Chat Rooms", description = "채팅방 API")
@SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH)
class ChatRoomController {

    private final LoginService accounts;
    private final ChatRoomService rooms;

    @GetMapping
    @Operation(summary = "내 채팅방 목록 조회")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인 필요")
    })
    List<ChatRoomSummary> listRooms(@AuthenticationPrincipal OidcUser user) {
        return rooms.listRooms(accounts.getUser(user.getSubject()).getId());
    }

    @PatchMapping("/{roomId}/read")
    @Operation(summary = "채팅방 읽음 처리")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "읽음 처리 성공"),
            @ApiResponse(responseCode = "400", description = "잘못된 요청"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "404", description = "채팅방을 찾을 수 없음")
    })
    ReadChatRoomResult markRead(@AuthenticationPrincipal OidcUser user, @PathVariable Long roomId,
                                  @Valid @RequestBody(required = false) ReadChatRoomRequest request) {
        return rooms.markRead(roomId, accounts.getUser(user.getSubject()).getId(),
                request == null ? null : request.getLastReadMessageId());
    }

    @PostMapping
    @Operation(summary = "채팅방 열기", description = "기존 채팅방이 있으면 200, 새로 생성하면 201을 반환합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "기존 채팅방 조회 성공"),
            @ApiResponse(responseCode = "201", description = "채팅방 생성 성공"),
            @ApiResponse(responseCode = "400", description = "잘못된 요청"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "404", description = "게시글을 찾을 수 없음")
    })
    ResponseEntity<ChatRoomSummary> openChatRoom(@AuthenticationPrincipal OidcUser user,
                                                 @Valid @RequestBody OpenChatRoomRequest request) {
        var requester = accounts.getUser(user.getSubject());
        var result = rooms.openChatRoom(request.getPostId(), requester.getId());

        return ResponseEntity.status(result.isCreated() ? HttpStatus.CREATED : HttpStatus.OK).body(result.getChatRoomSummary());
    }

}
