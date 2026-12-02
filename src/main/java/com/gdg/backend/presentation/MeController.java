package com.gdg.backend.presentation;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.application.UserService;
import com.gdg.backend.application.post.PostBookmarkService;
import com.gdg.backend.application.post.PostService;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.presentation.dto.AccountResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
class MeController {

    private final LoginService accounts;
    private final UserService users;
    private final PostService posts;
    private final PostBookmarkService bookmarks;

    @GetMapping("/posts")
    List<PostController.PostView> myPosts(@AuthenticationPrincipal OidcUser user,
                                          @RequestParam(required = false) String collection) {
        Long userId = accounts.getUser(user.getSubject()).getId();
        List<Post> found = "favorites".equals(collection) ? bookmarks.favorites(userId)
                : "recent".equals(collection) ? bookmarks.recent(userId)
                : posts.mine(userId, collection);
        return found.stream().map(PostController.PostView::from).toList();
    }

    /** 관심 글로 표시한다. 이미 관심 글이어도 같은 결과다. */
    @PutMapping("/favorites/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void favorite(@AuthenticationPrincipal OidcUser user, @PathVariable Long postId) {
        bookmarks.favorite(accounts.getUser(user.getSubject()).getId(), postId);
    }

    /** 관심 글에서 뺀다. 관심 글이 아니어도 같은 결과다. */
    @DeleteMapping("/favorites/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unfavorite(@AuthenticationPrincipal OidcUser user, @PathVariable Long postId) {
        bookmarks.unfavorite(accounts.getUser(user.getSubject()).getId(), postId);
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
