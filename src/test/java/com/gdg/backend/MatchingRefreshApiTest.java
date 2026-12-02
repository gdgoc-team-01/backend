package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gdg.backend.application.match.MatchingAttemptService;
import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.match.MatchingAttempt;
import com.gdg.backend.domain.match.MatchingAttemptRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.infra.ai.AiServerClient;
import com.gdg.backend.infra.ai.dto.AiMatchResponse;
import com.gdg.backend.infra.ai.dto.AiMatchResponse.Match;
import com.gdg.backend.infra.ai.dto.FoundMatchRequest;
import com.gdg.backend.infra.ai.dto.LostMatchRequest;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@TestPropertySource(properties = "ai.mask.enabled=true")
class MatchingRefreshApiTest {

    private static final String LOST_TIME =
            "{\"lastSeenAt\":\"2026-11-19T03:00:00Z\",\"noticedMissingAt\":\"2026-11-19T04:00:00Z\"}";
    private static final String FOUND_TIME = "{\"foundAt\":\"2026-11-19T05:00:00Z\"}";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired MatchingAttemptRepository attempts;
    @Autowired MatchingAttemptService attemptService;
    @Autowired EntityManager em;
    @Autowired RefreshAiClient ai;
    private ApiTestSupport support;

    @BeforeEach
    void setUp() {
        support = new ApiTestSupport(mvc, users);
        ai.reset();
    }

    @Test
    void lostAttemptIsRefreshedFromTheStoredInput() throws Exception {
        MockHttpSession me = support.registerAndLogin("rf-lost");
        Post a = posts.save(foundPost("A"));
        Post b = posts.save(foundPost("B"));
        ai.respond(new Match(a.getId(), 0.9));
        String id = createAttempt(me, lostDraft("에어팟 프로"));

        ai.respond(new Match(b.getId(), 0.9), new Match(a.getId(), 0.8));
        ai.lastLost = null;
        mvc.perform(support.signed(me, post("/api/matching/attempts/" + id + "/refresh")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.matchedAt").exists())
                .andExpect(jsonPath("$.candidatePostIds.length()").value(2))
                .andExpect(jsonPath("$.candidatePostIds[0]").value(b.getId().toString()))
                .andExpect(jsonPath("$.candidatePostIds[1]").value(a.getId().toString()));

        LostMatchRequest sent = ai.lastLost;
        assertThat(sent.itemName()).isEqualTo("에어팟 프로");
        assertThat(sent.description()).isEqualTo("흰색 케이스에 작은 흠집이 있습니다.");
        assertThat(sent.lastSeenAt()).isEqualTo(OffsetDateTime.parse("2026-11-19T12:00:00+09:00"));
        assertThat(sent.noticedMissingAt()).isEqualTo(OffsetDateTime.parse("2026-11-19T13:00:00+09:00"));
        assertThat(sent.location().x()).isEqualByComparingTo("530.25");
        assertThat(sent.location().y()).isEqualByComparingTo("725.81");

        mvc.perform(get("/api/matching/attempts").session(me))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].candidatePostIds[0]").value(b.getId().toString()))
                .andExpect(jsonPath("$[0].refreshableUntil").exists())
                .andExpect(jsonPath("$[0].description").doesNotExist())
                .andExpect(jsonPath("$[0].locationX").doesNotExist());
    }

    @Test
    void foundAttemptMatchesAndStoresOnlyTheMaskedPhoto() throws Exception {
        User owner = support.register("rf-found");
        MockHttpSession me = support.login("rf-found");
        Post lost = posts.save(lostPost("L"));
        ai.respond(new Match(lost.getId(), 0.9));
        byte[] original = ApiTestSupport.png();

        String id = createAttempt(me, foundDraft("지갑", original));

        assertThat(ai.maskCalls).isEqualTo(1);
        assertThat(ai.lastFoundImage).isEqualTo(ai.maskResult).isNotEqualTo(original);
        MatchingAttempt stored = attempts.findWithImageByIdAndUserId(Long.valueOf(id), owner.getId()).orElseThrow();
        assertThat(stored.getImage().getData()).isEqualTo(ai.maskResult);
        assertThat(stored.getDescription()).isNull();

        ai.lastFoundImage = null;
        mvc.perform(support.signed(me, post("/api/matching/attempts/" + id + "/refresh")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidatePostIds[0]").value(lost.getId().toString()));
        assertThat(ai.lastFoundImage).isEqualTo(ai.maskResult);
        assertThat(ai.maskCalls).isEqualTo(1);
    }

    @Test
    void onlyTheOwnerCanRefreshOrDeleteAnAttempt() throws Exception {
        MockHttpSession me = support.registerAndLogin("rf-own");
        MockHttpSession other = support.registerAndLogin("rf-own-o");
        String id = createAttempt(me, lostDraft("우산"));
        int calls = ai.matchCalls;

        mvc.perform(support.signed(other, post("/api/matching/attempts/" + id + "/refresh")))
                .andExpect(status().isNotFound());
        mvc.perform(support.signed(other, delete("/api/matching/attempts/" + id)))
                .andExpect(status().isNotFound());
        mvc.perform(support.signed(me, post("/api/matching/attempts/999999/refresh")))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/matching/attempts/" + id + "/refresh")).andExpect(status().is4xxClientError());

        assertThat(ai.matchCalls).isEqualTo(calls);
        mvc.perform(get("/api/matching/attempts").session(me)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void expiredInputCannotBeRefreshed() throws Exception {
        User owner = support.register("rf-exp");
        MockHttpSession me = support.login("rf-exp");
        String id = createAttempt(me, lostDraft("열쇠"));
        expire(owner, id);
        int calls = ai.matchCalls;

        mvc.perform(support.signed(me, post("/api/matching/attempts/" + id + "/refresh")))
                .andExpect(status().isGone());

        assertThat(ai.matchCalls).isEqualTo(calls);
        mvc.perform(get("/api/matching/attempts").session(me))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].refreshableUntil").doesNotExist());
    }

    @Test
    void purgingExpiredInputsKeepsTheHistoryButDropsTheStoredInput() throws Exception {
        User owner = support.register("rf-purge");
        MockHttpSession me = support.login("rf-purge");
        String id = createAttempt(me, foundDraft("지갑", ApiTestSupport.png()));
        expire(owner, id);
        long imagesBefore = imageCount();

        assertThat(attemptService.purgeExpiredInputs()).isGreaterThanOrEqualTo(1);

        assertThat(imageCount()).isEqualTo(imagesBefore - 1);
        MatchingAttempt purged = attempts.findWithImageByIdAndUserId(Long.valueOf(id), owner.getId()).orElseThrow();
        assertThat(purged.getImage()).isNull();
        assertThat(purged.getDescription()).isNull();
        assertThat(purged.getLocationX()).isNull();
        assertThat(purged.getInputExpiresAt()).isNull();
        mvc.perform(get("/api/matching/attempts").session(me))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("지갑"))
                .andExpect(jsonPath("$[0].refreshableUntil").doesNotExist());
        mvc.perform(support.signed(me, post("/api/matching/attempts/" + id + "/refresh")))
                .andExpect(status().isGone());
    }

    @Test
    void freshInputsSurviveThePurge() throws Exception {
        MockHttpSession me = support.registerAndLogin("rf-fresh");
        String id = createAttempt(me, lostDraft("지갑"));

        attemptService.purgeExpiredInputs();

        mvc.perform(support.signed(me, post("/api/matching/attempts/" + id + "/refresh")))
                .andExpect(status().isOk());
    }

    @Test
    void deletingAnAttemptAlsoDeletesTheStoredPhoto() throws Exception {
        MockHttpSession me = support.registerAndLogin("rf-del");
        String id = createAttempt(me, foundDraft("지갑", ApiTestSupport.png()));
        long imagesBefore = imageCount();

        mvc.perform(support.signed(me, delete("/api/matching/attempts/" + id))).andExpect(status().isNoContent());

        assertThat(imageCount()).isEqualTo(imagesBefore - 1);
        mvc.perform(get("/api/matching/attempts").session(me)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(support.signed(me, post("/api/matching/attempts/" + id + "/refresh")))
                .andExpect(status().isNotFound());
    }

    @Test
    void aiFailureOnRefreshKeepsThePreviousResult() throws Exception {
        MockHttpSession me = support.registerAndLogin("rf-fail");
        Post a = posts.save(foundPost("A"));
        ai.respond(new Match(a.getId(), 0.9));
        String id = createAttempt(me, lostDraft("에어팟"));
        String matchedAt = JsonPath.read(
                mvc.perform(get("/api/matching/attempts").session(me)).andReturn().getResponse()
                        .getContentAsString(), "$[0].matchedAt");

        ai.fail(HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "error", new HttpHeaders(),
                new byte[0], null));
        mvc.perform(support.signed(me, post("/api/matching/attempts/" + id + "/refresh")))
                .andExpect(status().isServiceUnavailable());

        mvc.perform(get("/api/matching/attempts").session(me))
                .andExpect(jsonPath("$[0].matchedAt").value(matchedAt))
                .andExpect(jsonPath("$[0].candidatePostIds[0]").value(a.getId().toString()));
    }

    @Test
    void refreshDoesNotRestoreInputsPurgedDuringTheAiCall() throws Exception {
        User owner = support.register("rf-race");
        MockHttpSession me = support.login("rf-race");
        String id = createAttempt(me, foundDraft("지갑", ApiTestSupport.png()));
        long imagesBefore = imageCount();

        ai.beforeAnswer = () -> CompletableFuture.runAsync(() -> {
            expire(owner, id);
            attemptService.purgeExpiredInputs();
        }).orTimeout(10, TimeUnit.SECONDS).join();

        mvc.perform(support.signed(me, post("/api/matching/attempts/" + id + "/refresh")))
                .andExpect(status().isGone());

        MatchingAttempt purged = attempts.findWithImageByIdAndUserId(Long.valueOf(id), owner.getId()).orElseThrow();
        assertThat(purged.getImage()).isNull();
        assertThat(purged.getInputExpiresAt()).isNull();
        assertThat(imageCount()).isEqualTo(imagesBefore - 1);
    }

    private void expire(User owner, String id) {
        MatchingAttempt attempt = attempts.findWithImageByIdAndUserId(Long.valueOf(id), owner.getId()).orElseThrow();
        attempt.storeInput(attempt.getDescription(), attempt.getLocationX(), attempt.getLocationY(),
                attempt.getImage(), OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(1));
        attempts.save(attempt);
    }

    private long imageCount() {
        return em.createQuery("select count(i) from PostImage i", Long.class).getSingleResult();
    }

    private String createAttempt(MockHttpSession session, MockMultipartHttpServletRequestBuilder form)
            throws Exception {
        var response = mvc.perform(support.signed(session, form)).andExpect(status().isCreated())
                .andReturn().getResponse();
        return JsonPath.read(response.getContentAsString(), "$.id");
    }

    private MockMultipartHttpServletRequestBuilder lostDraft(String title) {
        return multipart("/api/matching/attempts").param("kind", "lost").param("title", title)
                .param("description", "흰색 케이스에 작은 흠집이 있습니다.").param("time", LOST_TIME)
                .param("locationX", "530.25").param("locationY", "725.81").param("zoneLabel", "zone1");
    }

    private MockMultipartHttpServletRequestBuilder foundDraft(String title, byte[] image) {
        return multipart("/api/matching/attempts").file("image", image).param("kind", "found")
                .param("title", title).param("time", FOUND_TIME).param("locationX", "100")
                .param("locationY", "200").param("zoneLabel", "zone2");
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

    @TestConfiguration
    static class AiConfiguration {
        @Bean
        RefreshAiClient aiServerClient() {
            return new RefreshAiClient();
        }
    }

    /** 매칭과 마스킹을 모두 흉내 내는 AI 클라이언트. 받은 입력을 기록하고, 정해 둔 결과나 오류를 돌려준다. */
    static class RefreshAiClient extends AiServerClient {
        int matchCalls;
        int maskCalls;
        LostMatchRequest lastLost;
        byte[] lastFoundImage;
        byte[] maskResult;
        private AiMatchResponse response;
        private RuntimeException failure;
        Runnable beforeAnswer;

        RefreshAiClient() {
            super(RestClient.create());
            reset();
        }

        void reset() {
            matchCalls = 0;
            maskCalls = 0;
            lastLost = null;
            lastFoundImage = null;
            maskResult = jpeg();
            response = new AiMatchResponse(List.of());
            failure = null;
            beforeAnswer = () -> {};
        }

        void respond(Match... matches) {
            response = new AiMatchResponse(List.of(matches));
        }

        void fail(RuntimeException exception) {
            failure = exception;
        }

        @Override
        public AiMatchResponse matchLost(LostMatchRequest request) {
            matchCalls++;
            lastLost = request;
            return answer();
        }

        @Override
        public AiMatchResponse matchFound(FoundMatchRequest request) {
            matchCalls++;
            try {
                lastFoundImage = request.image().getBytes();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return answer();
        }

        @Override
        public byte[] mask(Resource image, MediaType contentType) {
            maskCalls++;
            return maskResult;
        }

        private AiMatchResponse answer() {
            beforeAnswer.run();
            if (failure != null) {
                throw failure;
            }
            return response;
        }

        private static byte[] jpeg() {
            var buffer = new ByteArrayOutputStream();
            try {
                ImageIO.write(new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB), "jpg", buffer);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return buffer.toByteArray();
        }
    }
}
