package com.gdg.backend.infra;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.presentation.dto.AccountResponse;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth/mobile")
class MobileLoginController {
    private static final String CALLBACK = "hobanuradar://auth";
    private static final String PENDING = MobileLoginController.class.getName();
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();
    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, Grant> grants = new ConcurrentHashMap<>();
    private final ObjectProvider<ClientRegistrationRepository> clients;
    private final LoginService accounts;

    MobileLoginController(ObjectProvider<ClientRegistrationRepository> clients, LoginService accounts) {
        this.clients = clients;
        this.accounts = accounts;
    }

    private record Pending(String state, String challenge) implements java.io.Serializable {}
    private record Grant(String challenge, Authentication login, Instant expires) {}
    record Exchange(String code, @JsonProperty("code_verifier") String verifier) {}

    @GetMapping("/login")
    void start(@RequestParam("redirect_uri") String redirect, @RequestParam("code_challenge") String challenge,
               HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!CALLBACK.equals(redirect) || !challenge.matches("[A-Za-z0-9_-]{43}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var registrations = clients.getIfAvailable();
        if (registrations == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(builder -> builder
                .additionalParameters(params -> params.put("prompt", "select_account")));
        var authorization = resolver.resolve(request, "google");
        new HttpSessionOAuth2AuthorizationRequestRepository().saveAuthorizationRequest(authorization, request, response);
        request.getSession().setAttribute(PENDING, new Pending(authorization.getState(), challenge));
        response.sendRedirect(authorization.getAuthorizationRequestUri());
    }

    private Pending takeAttempt(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(PENDING) instanceof Pending pending)
                || !pending.state().equals(request.getParameter("state"))) return null;
        session.removeAttribute(PENDING);
        return pending;
    }

    void success(HttpServletRequest request, HttpServletResponse response, Authentication login) throws IOException {
        Pending pending = takeAttempt(request);
        if (pending == null) {
            response.sendRedirect("/login/success");
            return;
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String code = BASE64.encodeToString(bytes);
        Instant now = Instant.now();
        grants.values().removeIf(grant -> !grant.expires().isAfter(now));
        grants.put(code, new Grant(pending.challenge(), login, now.plusSeconds(60)));
        response.setHeader("Cache-Control", "no-store");
        response.sendRedirect(CALLBACK + "?code=" + code);
    }

    void failure(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.sendRedirect(takeAttempt(request) == null ? "/login/failed" : CALLBACK + "?error=login_failed");
    }

    @PostMapping(value = "/session", consumes = MediaType.APPLICATION_JSON_VALUE)
    AccountResponse exchange(@RequestBody Exchange input, HttpServletRequest request, HttpServletResponse response)
            throws java.security.NoSuchAlgorithmException {
        if (input.code() == null || input.verifier() == null || !input.verifier().matches("[a-zA-Z0-9._~-]{43,128}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Grant grant = grants.get(input.code());
        String challenge = BASE64.encodeToString(MessageDigest.getInstance("SHA-256")
                .digest(input.verifier().getBytes(StandardCharsets.US_ASCII)));
        if (grant == null || !grant.expires().isAfter(Instant.now()) || !grant.challenge().equals(challenge)
                || !grants.remove(input.code(), grant)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        var account = accounts.getUser(((OidcUser) grant.login().getPrincipal()).getSubject());
        HttpSession previous = request.getSession(false);
        if (previous != null) previous.invalidate();
        new HttpSessionSecurityContextRepository().saveContext(new SecurityContextImpl(grant.login()), request, response);
        response.setHeader("Cache-Control", "no-store");
        return AccountResponse.from(account);
    }
}
