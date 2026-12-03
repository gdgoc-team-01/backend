package com.gdg.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class PostCompletionApiTest {

    private static final String LOST_TIME =
            "{\"lastSeenAt\":\"2026-11-19T03:00:00Z\",\"noticedMissingAt\":\"2026-11-19T04:00:00Z\"}";
    private static final String FOUND_TIME = "{\"foundAt\":\"2026-11-19T05:00:00Z\"}";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    private ApiTestSupport support;

    @BeforeEach
    void setUp() {
        support = new ApiTestSupport(mvc, users);
    }

    @Test
    void lostPostIsCompletedWithTheFinderAndStaysListedAsCompleted() throws Exception {
        MockHttpSession author = support.registerAndLogin("cp-lost-a");
        User finder = support.register("cp-lost-f");
        String id = create(author, "lost", "검은 지갑");
        support.openChat("cp-lost-f", id);

        mvc.perform(get("/api/posts/" + id)).andExpect(jsonPath("$.status").value("incomplete"));

        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"lost\",\"finderId\":\"" + finder.getId() + "\"}")))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/posts/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.finderId").doesNotExist())
                .andExpect(jsonPath("$.completedWithId").doesNotExist());
        mvc.perform(get("/api/posts").param("status", "completed"))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')]").isNotEmpty());
        mvc.perform(get("/api/posts").param("status", "incomplete"))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')]").isEmpty());
    }

    @Test
    void foundPostIsCompletedWithTheOwnerAndRepeatingTheRequestIsHarmless() throws Exception {
        MockHttpSession author = support.registerAndLogin("cp-found-a");
        User owner = support.register("cp-found-o");
        User other = support.register("cp-found-x");
        String id = create(author, "found", "지갑");
        support.openChat("cp-found-o", id);
        support.openChat("cp-found-x", id);
        String body = "{\"kind\":\"found\",\"ownerId\":\"" + owner.getId() + "\"}";

        mvc.perform(support.signed(author, complete(id, body))).andExpect(status().isNoContent());
        mvc.perform(support.signed(author, complete(id, body))).andExpect(status().isNoContent());
        // 이미 완료된 글은 다른 상대방으로 다시 요청해도 바뀌지 않는다.
        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"found\",\"ownerId\":\"" + other.getId() + "\"}")))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/posts/" + id)).andExpect(jsonPath("$.status").value("completed"));
    }

    @Test
    void completionIsRejectedForInvalidRequests() throws Exception {
        MockHttpSession author = support.registerAndLogin("cp-bad-a");
        MockHttpSession stranger = support.registerAndLogin("cp-bad-s");
        User partner = support.register("cp-bad-p");
        String id = create(author, "lost", "열쇠");
        support.openChat("cp-bad-p", id);
        String valid = "{\"kind\":\"lost\",\"finderId\":\"" + partner.getId() + "\"}";

        mvc.perform(complete(id, valid)).andExpect(status().is4xxClientError());
        mvc.perform(support.signed(stranger, complete(id, valid))).andExpect(status().isForbidden());
        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"found\",\"ownerId\":\"" + partner.getId() + "\"}")))
                .andExpect(status().isBadRequest());
        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"lost\"}"))).andExpect(status().isBadRequest());
        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"lost\",\"finderId\":\"abc\"}")))
                .andExpect(status().isBadRequest());
        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"lost\",\"finderId\":\"999999\"}")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/posts/" + id)).andExpect(jsonPath("$.status").value("incomplete"));

        mvc.perform(get("/api/posts").param("status", "done")).andExpect(status().isBadRequest());
    }

    /** 작성자는 채팅방 목록의 participantId로 상대방을 고른다. 이 글로 대화하지 않은 사람은 지정할 수 없다. */
    @Test
    void counterpartComesFromTheChatRoomsOfThePost() throws Exception {
        MockHttpSession author = support.registerAndLogin("cp-chat-a");
        User finder = support.register("cp-chat-f");
        User stranger = support.register("cp-chat-x");
        String id = create(author, "lost", "학생증");
        String other = create(author, "lost", "필통");
        support.openChat("cp-chat-f", id);
        support.openChat("cp-chat-x", other);

        mvc.perform(get("/api/chatrooms").session(author))
                .andExpect(jsonPath("$[?(@.postId == '" + id + "')].participantId").value(finder.getId().toString()));

        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"lost\",\"finderId\":\"" + stranger.getId() + "\"}")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/posts/" + id)).andExpect(jsonPath("$.status").value("incomplete"));

        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"lost\",\"finderId\":\"" + finder.getId() + "\"}")))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/posts/" + id)).andExpect(jsonPath("$.status").value("completed"));
    }

    @Test
    void authorCannotNameThemselvesAsTheCounterpart() throws Exception {
        User self = support.register("cp-self");
        MockHttpSession author = support.login("cp-self");
        String id = create(author, "lost", "우산");

        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"lost\",\"finderId\":\"" + self.getId() + "\"}")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/posts/" + id)).andExpect(jsonPath("$.status").value("incomplete"));
    }

    @Test
    void completedPostCannotBeEdited() throws Exception {
        MockHttpSession author = support.registerAndLogin("cp-edit-a");
        User finder = support.register("cp-edit-f");
        String id = create(author, "lost", "가방");
        support.openChat("cp-edit-f", id);
        mvc.perform(support.signed(author, complete(id, "{\"kind\":\"lost\",\"finderId\":\"" + finder.getId() + "\"}")))
                .andExpect(status().isNoContent());

        mvc.perform(support.signed(author, form(multipart(HttpMethod.PUT, "/api/posts/" + id), "lost", "수정한 가방")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/posts/" + id)).andExpect(jsonPath("$.title").value("가방"));
    }

    private AbstractMockHttpServletRequestBuilder<?> complete(String id, String json) {
        return patch("/api/posts/" + id + "/complete").contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private String create(MockHttpSession session, String kind, String title) throws Exception {
        var response = mvc.perform(support.signed(session, form(multipart("/api/posts"), kind, title)))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return JsonPath.read(response.getContentAsString(), "$.id");
    }

    private AbstractMockHttpServletRequestBuilder<?> form(AbstractMockHttpServletRequestBuilder<?> request,
                                                          String kind, String title) throws Exception {
        request.param("kind", kind).param("title", title).param("zoneLabel", "zone1")
                .param("locationX", "10").param("locationY", "20");
        if (kind.equals("lost")) {
            request.param("description", "설명").param("time", LOST_TIME);
        } else {
            request.param("time", FOUND_TIME);
            ((org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder) request)
                    .file("image", ApiTestSupport.png());
        }
        return request;
    }
}
