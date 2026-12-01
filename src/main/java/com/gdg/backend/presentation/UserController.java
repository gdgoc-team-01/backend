package com.gdg.backend.presentation;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.application.NicknameGenerator;
import com.gdg.backend.application.UserService;
import com.gdg.backend.config.SwaggerConfiguration;
import com.gdg.backend.domain.User;
import com.gdg.backend.presentation.dto.NicknameRecommendResponse;
import com.gdg.backend.presentation.dto.UserResponse;
import com.gdg.backend.presentation.dto.UserUpdateRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
@Tag(name = "Users", description = "사용자 조회 및 관리 API")
public class UserController {

    private final UserService userService;
    private final NicknameGenerator nicknameGenerator;
    private final LoginService accounts;

    @GetMapping("/nickname/recommend")
    @Operation(summary = "닉네임 추천")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "추천 성공"),
            @ApiResponse(responseCode = "500", description = "닉네임 생성 실패")
    })
    public NicknameRecommendResponse recommendNickname() {
        String nickname = nicknameGenerator.recommendNickname();
        return new NicknameRecommendResponse(nickname);
    }

    @GetMapping("/{id}")
    @Operation(summary = "사용자 조회")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "사용자를 찾을 수 없음")
    })
    public UserResponse getUser(@PathVariable Long id) {
        User user = userService.getUser(id);
        return new UserResponse(user.getId(), user.getNickname());
    }

    @PatchMapping("/{id}")
    @Operation(summary = "사용자 닉네임 수정", security = @SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "수정 성공"),
            @ApiResponse(responseCode = "400", description = "잘못된 요청"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "403", description = "본인 계정이 아님"),
            @ApiResponse(responseCode = "404", description = "사용자를 찾을 수 없음")
    })
    public UserResponse updateUser(
            @PathVariable Long id,
            @AuthenticationPrincipal OidcUser principal,
            @Valid @RequestBody UserUpdateRequest request) {
        requireOwner(id, principal);
        User user = userService.updateUser(id, request.nickname());
        return new UserResponse(user.getId(), user.getNickname());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "사용자 삭제", security = @SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "삭제 성공"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "403", description = "본인 계정이 아님"),
            @ApiResponse(responseCode = "404", description = "사용자를 찾을 수 없음")
    })
    public void deleteUser(@PathVariable Long id, @AuthenticationPrincipal OidcUser principal) {
        requireOwner(id, principal);
        userService.deleteUser(id);
    }

    private void requireOwner(Long id, OidcUser principal) {
        if (principal == null || !accounts.getUser(principal.getSubject()).getId().equals(id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }
}
