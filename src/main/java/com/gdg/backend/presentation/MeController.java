package com.gdg.backend.presentation;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.application.UserService;
import com.gdg.backend.application.post.PostService;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.presentation.dto.AccountResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
class MeController {

    private final LoginService accounts;
    private final UserService users;
    private final PostService posts;

    @GetMapping("/posts")
    List<PostController.PostView> myPosts(@AuthenticationPrincipal OidcUser user,
                                          @RequestParam(required = false) String collection) {
        Long userId = accounts.getUser(user.getSubject()).getId();
        return posts.mine(userId, collection).stream().map(PostController.PostView::from).toList();
    }

    @PatchMapping("/profile")
    AccountResponse updateProfile(@AuthenticationPrincipal OidcUser user, @RequestBody ProfileRequest request) {
        if (request.nickname() == null) {
            throw new DomainException("닉네임을 입력해주세요.");
        }
        Long userId = accounts.getUser(user.getSubject()).getId();
        return AccountResponse.from(users.updateUser(userId, request.nickname().strip()));
    }

    record ProfileRequest(String nickname) {}
}
