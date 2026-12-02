package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.infra.ai.dto.AiMatchResponse.Match;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.web.client.HttpServerErrorException;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class MatchingAttemptApiTest {

    private static final String LOST_TIME =
            "{\"lastSeenAt\":\"2026-11-19T03:00:00Z\",\"noticedMissingAt\":\"2026-11-19T04:00:00Z\"}";
    private static final String FOUND_TIME = "{\"foundAt\":\"2026-11-19T05:00:00Z\"}";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired MatchApiTest.StubAiServerClient ai;
    private ApiTestSupport support;

    @BeforeEach
    void setUp() {
        support = new ApiTestSupport(mvc, users);
        ai.reset();
    }

    @Test
    void lostAttemptKeepsOnlyOpenFoundCandidatesAndIsRecorded() throws Exception {
        MockHttpSession me = support.registerAndLogin("ma-lost");
        Post open = posts.save(foundPost("열린 습득글"));
        Post completed = foundPost("완료된 습득글");
        completed.complete(1L, OffsetDateTime.now());
        completed = posts.save(completed);
        Post lost = posts.save(lostPost("분실 글"));
        ai.respond(new Match(completed.getId(), 0.9), new Match(lost.getId(), 0.8), new Match(open.getId(), 0.7));

        mvc.perform(support.signed(me, lostDraft("에어팟 프로", "zone1")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.matchedAt").exists())
                .andExpect(jsonPath("$.candidatePostIds.length()").value(1))
                .andExpect(jsonPath("$.candidatePostIds[0]").value(open.getId().toString()))
                .andExpect(jsonPath("$.score").doesNotExist());

        mvc.perform(get("/api/matching/attempts").session(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].kind").value("lost"))
                .andExpect(jsonPath("$[0].title").value("에어팟 프로"))
                .andExpect(jsonPath("$[0].zoneLabel").value("zone1"))
                .andExpect(jsonPath("$[0].time.lastSeenAt").exists())
                .andExpect(jsonPath("$[0].time.noticedMissingAt").exists())
                .andExpect(jsonPath("$[0].time.foundAt").doesNotExist())
                .andExpect(jsonPath("$[0].createdAt").exists())
                .andExpect(jsonPath("$[0].matchedAt").exists())
                .andExpect(jsonPath("$[0].candidatePostIds[0]").value(open.getId().toString()))
                .andExpect(jsonPath("$[0].description").doesNotExist())
                .andExpect(jsonPath("$[0].locationX").doesNotExist())
                .andExpect(jsonPath("$[0].locationY").doesNotExist());
    }

    @Test
    void foundAttemptReturnsLostCandidates() throws Exception {
        MockHttpSession me = support.registerAndLogin("ma-found");
        Post lost = posts.save(lostPost("검정 지갑"));
        ai.respond(new Match(lost.getId(), 0.95));

        mvc.perform(support.signed(me, foundDraft("지갑")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.candidatePostIds[0]").value(lost.getId().toString()));

        mvc.perform(get("/api/matching/attempts").session(me))
                .andExpect(jsonPath("$[0].kind").value("found"))
                .andExpect(jsonPath("$[0].time.foundAt").exists())
                .andExpect(jsonPath("$[0].time.lastSeenAt").doesNotExist());
    }

    @Test
    void noCandidatesIsStillRecordedWithAnEmptyList() throws Exception {
        MockHttpSession me = support.registerAndLogin("ma-empty");
        ai.respond();

        mvc.perform(support.signed(me, lostDraft("우산", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.candidatePostIds.length()").value(0));
        mvc.perform(get("/api/matching/attempts").session(me))
                .andExpect(jsonPath("$[0].candidatePostIds.length()").value(0))
                .andExpect(jsonPath("$[0].zoneLabel").doesNotExist());
    }

    @Test
    void historyIsNewestFirstAndSeparatePerUser() throws Exception {
        MockHttpSession me = support.registerAndLogin("ma-hist");
        MockHttpSession other = support.registerAndLogin("ma-hist-o");
        ai.respond();

        mvc.perform(support.signed(me, lostDraft("첫 번째", "zone1"))).andExpect(status().isCreated());
        mvc.perform(support.signed(me, lostDraft("두 번째", "zone2"))).andExpect(status().isCreated());

        mvc.perform(get("/api/matching/attempts").session(me))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].title").value("두 번째"))
                .andExpect(jsonPath("$[1].title").value("첫 번째"));
        mvc.perform(get("/api/matching/attempts").session(other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/matching/attempts")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidDraftsAreRejectedWithoutCallingAiOrRecording() throws Exception {
        MockHttpSession me = support.registerAndLogin("ma-bad");

        mvc.perform(support.signed(me, lostDraft("에어팟", "zone9"))).andExpect(status().isBadRequest());
        mvc.perform(support.signed(me, form("lost", "에어팟", "설명", LOST_TIME, null, "20", "zone1")))
                .andExpect(status().isBadRequest());
        mvc.perform(support.signed(me, form("found", "지갑", null, FOUND_TIME, "10", "20", "zone1")))
                .andExpect(status().isBadRequest());
        mvc.perform(lostDraft("에어팟", "zone1")).andExpect(status().is4xxClientError());

        assertThat(ai.calls).isZero();
        mvc.perform(get("/api/matching/attempts").session(me)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aiFailureIsReportedAndNotRecorded() throws Exception {
        MockHttpSession me = support.registerAndLogin("ma-fail");
        ai.fail(HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "error", new HttpHeaders(),
                new byte[0], null));

        mvc.perform(support.signed(me, lostDraft("에어팟", "zone1"))).andExpect(status().isServiceUnavailable());

        mvc.perform(get("/api/matching/attempts").session(me)).andExpect(jsonPath("$.length()").value(0));
    }

    private MockMultipartHttpServletRequestBuilder lostDraft(String title, String zone) {
        return form("lost", title, "흰색 케이스에 작은 흠집이 있습니다.", LOST_TIME, "530.25", "725.81", zone);
    }

    private MockMultipartHttpServletRequestBuilder foundDraft(String title) throws Exception {
        return form("found", title, null, FOUND_TIME, "100", "200", "zone2").file("image", ApiTestSupport.png());
    }

    private MockMultipartHttpServletRequestBuilder form(String kind, String title, String description, String time,
                                                        String x, String y, String zone) {
        var form = multipart("/api/matching/attempts").param("kind", kind).param("title", title);
        if (description != null) form.param("description", description);
        if (time != null) form.param("time", time);
        if (x != null) form.param("locationX", x);
        if (y != null) form.param("locationY", y);
        if (zone != null) form.param("zoneLabel", zone);
        return form;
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
        MatchApiTest.StubAiServerClient aiServerClient() {
            return new MatchApiTest.StubAiServerClient();
        }
    }
}
