package com.gdg.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class MeApiTest {

    private static final String LOST_TIME =
            "{\"lastSeenAt\":\"2026-11-19T03:00:00Z\",\"noticedMissingAt\":\"2026-11-19T04:00:00Z\"}";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    private ApiTestSupport support;

    @BeforeEach
    void setUp() {
        support = new ApiTestSupport(mvc, users);
    }

    @Test
    void authMeReturnsTheLoggedInAccountWithEmail() throws Exception {
        User user = support.register("me-auth");
        MockHttpSession session = support.login("me-auth");

        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(user.getId().toString()))
                .andExpect(jsonPath("$.email").value("me-auth@example.com"))
                .andExpect(jsonPath("$.nickname").value("me-auth"));
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void authLogoutRequiresCsrfAndEndsTheSession() throws Exception {
        MockHttpSession session = support.registerAndLogin("me-logout");

        mvc.perform(post("/api/auth/logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk());

        mvc.perform(support.signed(session, post("/api/auth/logout")))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("JSESSIONID", 0));
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void myPostsListsOnlyMyOwnPostsNewestFirst() throws Exception {
        MockHttpSession me = support.registerAndLogin("me-posts");
        MockHttpSession other = support.registerAndLogin("me-posts-o");
        String first = createLost(me, "첫 번째");
        String second = createLost(me, "두 번째");
        createLost(other, "남의 글");

        mvc.perform(get("/api/me/posts").param("collection", "authored").session(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(second))
                .andExpect(jsonPath("$[1].id").value(first));
        mvc.perform(get("/api/me/posts").param("collection", "authored")).andExpect(status().isUnauthorized());
    }

    @Test
    void recoveredAndReturnedFollowTheCompletionRelation() throws Exception {
        support.register("me-rel-own");
        MockHttpSession ownerSession = support.login("me-rel-own");
        User finder = support.register("me-rel-fnd");
        MockHttpSession finderSession = support.login("me-rel-fnd");
        String lost = createLost(ownerSession, "잃어버린 지갑");
        support.openChat("me-rel-fnd", lost);
        mvc.perform(support.signed(ownerSession, patch("/api/posts/" + lost + "/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\":\"lost\",\"finderId\":\"" + finder.getId() + "\"}")))
                .andExpect(status().isNoContent());

        // 분실자는 되찾았고, 찾아준 사람은 돌려준 것으로 집계된다.
        mvc.perform(get("/api/me/posts").param("collection", "recovered").session(ownerSession))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(lost));
        mvc.perform(get("/api/me/posts").param("collection", "returned").session(ownerSession))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/me/posts").param("collection", "returned").session(finderSession))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(lost));
        mvc.perform(get("/api/me/posts").param("collection", "recovered").session(finderSession))
                .andExpect(jsonPath("$.length()").value(0));
        // 작성한 글에는 완료 여부와 상관없이 남아 있다.
        mvc.perform(get("/api/me/posts").param("collection", "authored").session(ownerSession))
                .andExpect(jsonPath("$[0].status").value("completed"));
    }

    @Test
    void unknownOrMissingCollectionIsRejected() throws Exception {
        MockHttpSession me = support.registerAndLogin("me-coll");

        mvc.perform(get("/api/me/posts").param("collection", "favorites").session(me))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/me/posts").param("collection", "recent").session(me))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/me/posts").param("collection", "unknown").session(me))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/me/posts").session(me)).andExpect(status().isBadRequest());
    }

    @Test
    void profileNicknameIsTrimmedAndValidated() throws Exception {
        MockHttpSession me = support.registerAndLogin("me-prof");
        support.register("me-taken");

        mvc.perform(support.signed(me, profile("  호반우  ")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("호반우"))
                .andExpect(jsonPath("$.email").value("me-prof@example.com"));
        mvc.perform(get("/api/auth/me").session(me)).andExpect(jsonPath("$.nickname").value("호반우"));

        mvc.perform(support.signed(me, profile("me-taken"))).andExpect(status().isConflict());
        mvc.perform(support.signed(me, profile("열세글자를넘는아주긴닉네임입니다"))).andExpect(status().isBadRequest());
        mvc.perform(support.signed(me, profile("   "))).andExpect(status().isBadRequest());
        mvc.perform(support.signed(me, patch("/api/me/profile").contentType(MediaType.APPLICATION_JSON)
                        .content("{}")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/me").session(me)).andExpect(jsonPath("$.nickname").value("호반우"));
    }

    private AbstractMockHttpServletRequestBuilder<?> profile(String nickname) {
        return patch("/api/me/profile").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"" + nickname + "\"}");
    }

    private String createLost(MockHttpSession session, String title) throws Exception {
        var request = multipart("/api/posts").param("kind", "lost").param("title", title)
                .param("zoneLabel", "zone1").param("locationX", "10").param("locationY", "20")
                .param("description", "설명").param("time", LOST_TIME);
        var response = mvc.perform(support.signed(session, request)).andExpect(status().isCreated())
                .andReturn().getResponse();
        return JsonPath.read(response.getContentAsString(), "$.id");
    }
}
