package com.gdg.backend.presentation;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.config.SwaggerConfiguration;
import com.gdg.backend.presentation.dto.AccountResponse;
import com.gdg.backend.presentation.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Google 로그인 및 세션 API")
class LoginController {

    private final LoginService accounts;

    @GetMapping(value = "/", produces = "text/html;charset=UTF-8")
    @Operation(summary = "로그인 페이지 조회")
    Resource loginPage() {
        return new ClassPathResource("templates/login.html");
    }

    @GetMapping(value = "/login/success", produces = "text/html;charset=UTF-8")
    @Operation(summary = "로그인 성공 페이지 조회", security = @SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH))
    Resource success() {
        return new ClassPathResource("templates/login-success.html");
    }

    @GetMapping(value = "/login/failed", produces = "text/html;charset=UTF-8")
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    @Operation(summary = "로그인 실패 페이지 조회")
    @ApiResponse(responseCode = "401", description = "로그인 실패")
    Resource failure() {
        return loginPage();
    }

    @GetMapping("/me")
    @Operation(summary = "내 사용자 정보 조회", security = @SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인 필요")
    })
    UserResponse me(@AuthenticationPrincipal OidcUser principal) {
        var user = accounts.getUser(principal.getSubject());
        return new UserResponse(user.getId(), user.getNickname());
    }

    /** 프론트 명세 경로. /me와 달리 이메일을 포함하고 ID를 문자열로 내려준다. */
    @GetMapping("/api/auth/me")
    @Operation(summary = "내 계정 정보 조회", description = "이메일을 포함한 로그인 사용자 정보입니다. id는 문자열입니다.",
            security = @SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인 필요")
    })
    AccountResponse authMe(@AuthenticationPrincipal OidcUser principal) {
        return AccountResponse.from(accounts.getUser(principal.getSubject()));
    }

    @GetMapping("/csrf")
    @Operation(
            summary = "CSRF 토큰 조회",
            description = "로그인한 현재 세션의 CSRF 토큰을 발급합니다. 입력값은 없습니다. "
                    + "외부 클라이언트는 응답의 headerName과 token을 HTTP 헤더로 전달하고, "
                    + "Swagger UI는 상태 변경 요청 전에 이 API를 자동 호출합니다.",
            security = @SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH)
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "CSRF 토큰 조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인 필요")
    })
    CsrfResponse csrf(@Parameter(hidden = true) CsrfToken csrfToken) {
        return new CsrfResponse(csrfToken.getHeaderName(), csrfToken.getToken());
    }

    record CsrfResponse(String headerName, String token) {
    }
}
