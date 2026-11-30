package com.gdg.backend.presentation;

import com.gdg.backend.application.GoogleAccountService;
import com.gdg.backend.application.chat.ChatRoomService;
import com.gdg.backend.application.chat.dto.ChatRoomSummary;
import com.gdg.backend.presentation.dto.OpenChatRoomRequest;
import com.gdg.backend.application.chat.dto.ReadChatRoomResult;
import com.gdg.backend.presentation.dto.ReadChatRoomRequest;
import jakarta.validation.Valid;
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
class ChatRoomController {

    private final GoogleAccountService accounts;
    private final ChatRoomService rooms;

    @GetMapping
    List<ChatRoomSummary> listRooms(@AuthenticationPrincipal OidcUser user) {
        return rooms.listRooms(accounts.getUser(user.getSubject()).getId());
    }

    @PatchMapping("/{roomId}/read")
    ReadChatRoomResult markRead(@AuthenticationPrincipal OidcUser user, @PathVariable Long roomId,
                                  @Valid @RequestBody(required = false) ReadChatRoomRequest request) {
        return rooms.markRead(roomId, accounts.getUser(user.getSubject()).getId(),
                request == null ? null : request.getLastReadMessageId());
    }

    @PostMapping
    ResponseEntity<ChatRoomSummary> openChatRoom(@AuthenticationPrincipal OidcUser user,
                                                 @Valid @RequestBody OpenChatRoomRequest request) {
        var requester = accounts.getUser(user.getSubject());
        var result = rooms.openChatRoom(request.getPostId(), requester.getId());

        return ResponseEntity.status(result.isCreated() ? HttpStatus.CREATED : HttpStatus.OK).body(result.getChatRoomSummary());
    }

}
