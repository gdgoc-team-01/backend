package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.infra.ai.AiServerClient;
import com.gdg.backend.infra.ai.dto.AiMatchResponse;
import com.gdg.backend.infra.ai.dto.AiMatchResponse.Match;
import com.gdg.backend.infra.ai.dto.FoundMatchRequest;
import com.gdg.backend.infra.ai.dto.LostMatchRequest;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class MatchApiTest {

    private static final String LOST_TIME =
            "{\"lastSeenAt\":\"2026-11-19T03:00:00Z\",\"noticedMissingAt\":\"2026-11-19T04:00:00Z\"}";
    private static final String FOUND_TIME = "{\"foundAt\":\"2026-11-19T05:00:00Z\"}";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired StubAiServerClient ai;

    @BeforeEach
    void resetAi() {
        ai.reset();
    }

    @Test
    void lostDraftReturnsOnlyFoundPostsInAiOrderWithoutScoreOrCoordinates() throws Exception {
        Post first = posts.save(foundPost("지갑"));
        Post second = posts.save(foundPost("에어팟"));
        Post lost = posts.save(lostPost("분실 글은 후보가 될 수 없음"));
        ai.respond(new Match(second.getId(), 0.91), new Match(lost.getId(), 0.88),
                new Match(999_999L, 0.80), new Match(first.getId(), 0.70), new Match(second.getId(), 0.60));

        mvc.perform(lostDraft(session("match-lost-user")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(second.getId().toString()))
                .andExpect(jsonPath("$[1].id").value(first.getId().toString()))
                .andExpect(jsonPath("$[0].kind").value("found"))
                .andExpect(jsonPath("$[0].score").doesNotExist())
                .andExpect(jsonPath("$[0].locationX").doesNotExist())
                .andExpect(jsonPath("$[0].locationY").doesNotExist());

        LostMatchRequest sent = ai.lastLost;
        assertThat(sent.itemName()).isEqualTo("에어팟 프로");
        assertThat(sent.lastSeenAt()).isEqualTo(OffsetDateTime.parse("2026-11-19T12:00:00+09:00"));
        assertThat(sent.noticedMissingAt()).isEqualTo(OffsetDateTime.parse("2026-11-19T13:00:00+09:00"));
        assertThat(sent.location().x()).isEqualByComparingTo("530.25");
        assertThat(sent.location().y()).isEqualByComparingTo("725.81");
    }

    @Test
    void foundDraftReturnsLostPostsAndSendsImageToAi() throws Exception {
        Post lost = posts.save(lostPost("검정 지갑"));
        Post found = posts.save(foundPost("다른 습득 글"));
        ai.respond(new Match(found.getId(), 0.95), new Match(lost.getId(), 0.90));

        mvc.perform(foundDraft(session("match-found-user"), png()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(lost.getId().toString()))
                .andExpect(jsonPath("$[0].kind").value("lost"));

        FoundMatchRequest sent = ai.lastFound;
        assertThat(sent.itemName()).isEqualTo("지갑");
        assertThat(sent.description()).isNull();
        assertThat(sent.foundAt()).isEqualTo(OffsetDateTime.parse("2026-11-19T14:00:00+09:00"));
        assertThat(sent.image().getSize()).isPositive();
    }

    @Test
    void noCandidatesReturnsEmptyList() throws Exception {
        ai.respond();

        mvc.perform(lostDraft(session("match-empty-user")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(multipart("/api/matches").param("kind", "lost"))
                .andExpect(status().is4xxClientError());
        assertThat(ai.calls).isZero();
    }

    @Test
    void invalidDraftsAreRejectedWithoutCallingAi() throws Exception {
        MockHttpSession user = session("match-invalid-user");
        String desc = "흰색 케이스";
        String reversed =
                "{\"lastSeenAt\":\"2026-11-19T05:00:00Z\",\"noticedMissingAt\":\"2026-11-19T04:00:00Z\"}";

        mvc.perform(signed(user, form("lost", desc, reversed, "10", "20"))).andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("lost", desc, LOST_TIME, "1253", "20"))).andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("lost", desc, LOST_TIME, "10", "-1"))).andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("lost", desc, LOST_TIME, null, "20"))).andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("lost", " ", LOST_TIME, "10", "20"))).andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("lost", null, LOST_TIME, "10", "20"))).andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("other", desc, LOST_TIME, "10", "20"))).andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("lost", desc, "not-json", "10", "20"))).andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("lost", desc, null, "10", "20"))).andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("found", null, FOUND_TIME, "10", "20")))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("found", null, FOUND_TIME, "10", "20")
                .file("image", "not an image".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("found", null, "{}", "10", "20").file("image", png())))
                .andExpect(status().isBadRequest());

        assertThat(ai.calls).isZero();
    }

    @Test
    void itemNameIsLimitedToWhatTheAiServerAccepts() throws Exception {
        MockHttpSession user = session("match-name-user");

        mvc.perform(signed(user, form("lost", "가".repeat(101), "설명", LOST_TIME, "10", "20")))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("found", "나".repeat(101), null, FOUND_TIME, "10", "20")
                .file("image", png())))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(user, form("lost", " ", "설명", LOST_TIME, "10", "20")))
                .andExpect(status().isBadRequest());
        assertThat(ai.calls).isZero();

        mvc.perform(signed(user, form("lost", "가".repeat(100), "설명", LOST_TIME, "10", "20")))
                .andExpect(status().isOk());
        assertThat(ai.calls).isEqualTo(1);
    }

    @Test
    void aiServerFailureIsNotTurnedIntoAnEmptyResult() throws Exception {
        MockHttpSession user = session("match-failure-user");

        ai.fail(serverError(HttpStatus.INTERNAL_SERVER_ERROR));
        mvc.perform(lostDraft(user)).andExpect(status().isServiceUnavailable());

        ai.fail(serverError(HttpStatus.SERVICE_UNAVAILABLE));
        mvc.perform(lostDraft(user)).andExpect(status().isServiceUnavailable());

        ai.fail(new ResourceAccessException("timeout"));
        mvc.perform(lostDraft(user)).andExpect(status().isServiceUnavailable());
    }

    @Test
    void aiRejectionOfTheRequestIsReportedAsBadRequest() throws Exception {
        MockHttpSession user = session("match-reject-user");

        ai.fail(clientError(HttpStatus.UNPROCESSABLE_ENTITY));
        mvc.perform(lostDraft(user)).andExpect(status().isBadRequest());

        ai.fail(clientError(HttpStatus.UNSUPPORTED_MEDIA_TYPE));
        mvc.perform(foundDraft(user, png())).andExpect(status().isBadRequest());
    }

    private AbstractMockHttpServletRequestBuilder<?> lostDraft(MockHttpSession session) throws Exception {
        return signed(session, form("lost", "흰색 케이스에 작은 흠집이 있습니다.", LOST_TIME, "530.25", "725.81"));
    }

    private AbstractMockHttpServletRequestBuilder<?> foundDraft(MockHttpSession session, byte[] image)
            throws Exception {
        return signed(session, form("found", null, FOUND_TIME, "100", "200").file("image", image));
    }

    private MockMultipartHttpServletRequestBuilder form(String kind, String description, String time,
                                                        String x, String y) {
        return form(kind, kind.equals("lost") ? "에어팟 프로" : "지갑", description, time, x, y);
    }

    private MockMultipartHttpServletRequestBuilder form(String kind, String title, String description, String time,
                                                        String x, String y) {
        var form = multipart("/api/matches").param("kind", kind).param("title", title);
        if (description != null) form.param("description", description);
        if (time != null) form.param("time", time);
        if (x != null) form.param("locationX", x);
        if (y != null) form.param("locationY", y);
        return form;
    }

    private static HttpServerErrorException serverError(HttpStatus status) {
        return HttpServerErrorException.create(status, status.getReasonPhrase(), new HttpHeaders(), new byte[0], null);
    }

    private static HttpClientErrorException clientError(HttpStatus status) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(), new HttpHeaders(), new byte[0], null);
    }

    private Post foundPost(String title) {
        return new Post(PostType.FOUND, title, null, new BigDecimal("100"), new BigDecimal("200"),
                null, null, OffsetDateTime.parse("2026-11-19T05:00:00Z"), "https://example.com/found.png");
    }

    private Post lostPost(String title) {
        return new Post(PostType.LOST, title, "검정색 카드지갑", new BigDecimal("100"), new BigDecimal("200"),
                OffsetDateTime.parse("2026-11-19T03:00:00Z"), OffsetDateTime.parse("2026-11-19T04:00:00Z"),
                null, null);
    }

    private byte[] png() throws Exception {
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "png", buffer);
        return buffer.toByteArray();
    }

    private MockHttpSession session(String subject) {
        users.save(User.fromGoogle(subject + "@example.com", "u" + Math.abs(subject.hashCode() % 100_000_000), subject));
        var principal = new DefaultOidcUser(List.of(), OidcIdToken.withTokenValue("test").subject(subject).build());
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of());
        var session = new MockHttpSession();
        session.setAttribute(SPRING_SECURITY_CONTEXT_KEY, new SecurityContextImpl(authentication));
        return session;
    }

    private AbstractMockHttpServletRequestBuilder<?> signed(MockHttpSession session,
                                                           AbstractMockHttpServletRequestBuilder<?> request)
            throws Exception {
        String csrf = mvc.perform(get("/csrf").session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String header = JsonPath.read(csrf, "$.headerName");
        String token = JsonPath.read(csrf, "$.token");
        return request.session(session).header(header, token);
    }

    @TestConfiguration
    static class AiConfiguration {
        @Bean
        StubAiServerClient aiServerClient() {
            return new StubAiServerClient();
        }
    }

    static class StubAiServerClient extends AiServerClient {
        int calls;
        LostMatchRequest lastLost;
        FoundMatchRequest lastFound;
        private AiMatchResponse response = new AiMatchResponse(List.of());
        private RuntimeException failure;

        StubAiServerClient() {
            super(RestClient.create());
        }

        void reset() {
            calls = 0;
            lastLost = null;
            lastFound = null;
            response = new AiMatchResponse(List.of());
            failure = null;
        }

        void respond(Match... matches) {
            response = new AiMatchResponse(List.of(matches));
        }

        void fail(RuntimeException exception) {
            failure = exception;
        }

        @Override
        public AiMatchResponse matchLost(LostMatchRequest request) {
            calls++;
            lastLost = request;
            return answer();
        }

        @Override
        public AiMatchResponse matchFound(FoundMatchRequest request) {
            calls++;
            lastFound = request;
            return answer();
        }

        private AiMatchResponse answer() {
            if (failure != null) {
                throw failure;
            }
            return response;
        }
    }
}
