package com.gdg.backend.infra;

import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.security.oauth2.client.registration.google.client-id=test",
        "spring.security.oauth2.client.registration.google.client-secret=test"
})
@ActiveProfiles("local")
@AutoConfigureMockMvc
class MobileLoginTest {
    @Autowired MockMvc mvc;
    @Autowired MobileLoginController mobile;
    @Autowired UserRepository users;

    @Test
    void nativeClientGetsItsOwnAuthenticatedSession() throws Exception {
        String verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
        var browser = mvc.perform(get("/api/auth/mobile/login")
                        .param("redirect_uri", "hobanuradar://auth")
                        .param("code_challenge", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"))
                .andExpect(status().is3xxRedirection()).andReturn();
        var authorization = UriComponentsBuilder.fromUriString(browser.getResponse().getRedirectedUrl()).build();
        assertThat(authorization.getHost()).isEqualTo("accounts.google.com");
        var callback = new MockHttpServletRequest();
        callback.setSession((MockHttpSession) browser.getRequest().getSession());
        callback.setParameter("state", org.springframework.web.util.UriUtils.decode(authorization.getQueryParams().getFirst("state"),
                java.nio.charset.StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        users.save(User.fromGoogle("mobile@example.com", "mobile", "mobile"));
        var principal = new DefaultOidcUser(List.of(), OidcIdToken.withTokenValue("test").subject("mobile").build());
        mobile.success(callback, response, UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
        URI redirect = URI.create(response.getRedirectedUrl());
        assertThat(redirect.toString()).startsWith("hobanuradar://auth?code=");
        String code = UriComponentsBuilder.fromUri(redirect).build().getQueryParams().getFirst("code");
        String body = "{\"code\":\"" + code + "\",\"code_verifier\":\"" + verifier + "\"}";
        mvc.perform(post("/api/auth/mobile/session").contentType("application/json")
                .content(body.replace(verifier, "x".repeat(43)))).andExpect(status().isUnauthorized());
        var exchange = mvc.perform(post("/api/auth/mobile/session").contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("mobile@example.com")).andReturn();
        var app = (MockHttpSession) exchange.getRequest().getSession(false);
        assertThat(app.getId()).isNotEqualTo(callback.getSession().getId());
        mvc.perform(get("/api/auth/me").session(app)).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("mobile@example.com"));
        mvc.perform(post("/api/auth/mobile/session").contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void callbackMustBeTheInstalledApp() throws Exception {
        mvc.perform(get("/api/auth/mobile/login").param("redirect_uri", "https://example.com")
                        .param("code_challenge", "a".repeat(43)))
                .andExpect(status().isBadRequest());
    }
}
