package com.gdg.backend;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"server.forward-headers-strategy=framework", "springdoc.cache.disabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("local")
class SwaggerApiTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void apiDocsUseForwardedHttpsAndHideInjectedCsrfParameter() throws Exception {
        // When / Then
        mvc.perform(get("/v3/api-docs")
                        .header("X-Forwarded-Proto", "https")
                        .header("X-Forwarded-Host", "hobanwooradar.duckdns.org")
                        .header("X-Forwarded-Port", "443"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("https://hobanwooradar.duckdns.org"))
                .andExpect(jsonPath("$.paths['/csrf'].get.parameters").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.CsrfResponse.properties.headerName").exists())
                .andExpect(jsonPath("$.components.schemas.CsrfResponse.properties.token").exists())
                .andExpect(jsonPath("$.components.securitySchemes.csrfAuth.name").value("X-CSRF-TOKEN"))
                .andExpect(jsonPath("$.paths['/api/posts'].post.security[0].sessionAuth").exists())
                .andExpect(jsonPath("$.paths['/api/posts'].post.security[0].csrfAuth").exists())
                .andExpect(jsonPath("$.paths['/api/posts'].post.parameters[?(@.name == 'X-CSRF-TOKEN')]").doesNotExist())
                .andExpect(jsonPath("$.paths['/logout'].post.security[0].csrfAuth").exists());
    }

    @Test
    void swaggerInitializerUsesSessionTokenInterceptorInsteadOfCookieToken() throws Exception {
        // Given
        String interceptor = new ClassPathResource("swagger-ui/csrf-request-interceptor.js")
                .getContentAsString(UTF_8).strip();

        // When / Then
        mvc.perform(get("/swagger-ui/swagger-initializer.js"))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString(UTF_8),
                        containsString("requestInterceptor: " + interceptor)))
                .andExpect(content().string(not(containsString("document.cookie"))));
    }

    @Test
    void csrfTokenRequiresLoginAndOnlyAuthorizesItsOwnSession() throws Exception {
        // Given
        mvc.perform(get("/csrf")).andExpect(status().isUnauthorized());
        MockHttpSession owner = authenticatedSession();
        MockHttpSession other = authenticatedSession();
        String response = mvc.perform(get("/csrf").session(owner))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.headerName").value("X-CSRF-TOKEN"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(response, "$.token");

        // When / Then
        mvc.perform(post("/logout").session(owner)).andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(other).header("X-CSRF-TOKEN", token))
                .andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(owner).header("X-CSRF-TOKEN", token))
                .andExpect(status().isNoContent());
        mvc.perform(get("/csrf")).andExpect(status().isUnauthorized());
    }

    private MockHttpSession authenticatedSession() {
        var authentication = UsernamePasswordAuthenticationToken.authenticated("swagger-user", null, List.of());
        var session = new MockHttpSession();
        session.setAttribute(SPRING_SECURITY_CONTEXT_KEY, new SecurityContextImpl(authentication));
        return session;
    }
}
