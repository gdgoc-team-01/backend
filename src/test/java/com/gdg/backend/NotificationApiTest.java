package com.gdg.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.notification.Notification;
import com.gdg.backend.domain.notification.NotificationRepository;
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
class NotificationApiTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired NotificationRepository notifications;
    private ApiTestSupport support;

    @BeforeEach
    void setUp() {
        support = new ApiTestSupport(mvc, users);
    }

    @Test
    void settingsStartWithDefaultsAndUpdateOnlyTheGivenValues() throws Exception {
        MockHttpSession me = support.registerAndLogin("nt-set");

        mvc.perform(get("/api/me/notification-settings").session(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chatNotification").value(true))
                .andExpect(jsonPath("$.matchingNotification").value(true))
                .andExpect(jsonPath("$.pushNotification").value(false));

        // 같은 요청을 다시 보내도 값이 뒤집히지 않는다.
        for (int i = 0; i < 2; i++) {
            mvc.perform(support.signed(me, updateSettings("{\"matchingNotification\":false}")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.chatNotification").value(true))
                    .andExpect(jsonPath("$.matchingNotification").value(false))
                    .andExpect(jsonPath("$.pushNotification").value(false));
        }
        mvc.perform(support.signed(me, updateSettings("{\"pushNotification\":true,\"chatNotification\":false}")))
                .andExpect(jsonPath("$.chatNotification").value(false))
                .andExpect(jsonPath("$.matchingNotification").value(false))
                .andExpect(jsonPath("$.pushNotification").value(true));
        mvc.perform(get("/api/me/notification-settings").session(me))
                .andExpect(jsonPath("$.chatNotification").value(false))
                .andExpect(jsonPath("$.pushNotification").value(true));
    }

    @Test
    void settingsAreSeparatePerUserAndRequireAValue() throws Exception {
        MockHttpSession me = support.registerAndLogin("nt-own");
        MockHttpSession other = support.registerAndLogin("nt-other");

        mvc.perform(support.signed(me, updateSettings("{\"pushNotification\":true}"))).andExpect(status().isOk());
        mvc.perform(get("/api/me/notification-settings").session(other))
                .andExpect(jsonPath("$.pushNotification").value(false));

        mvc.perform(support.signed(me, updateSettings("{}"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/me/notification-settings")).andExpect(status().isUnauthorized());
    }

    @Test
    void notificationsAreListedNewestFirstAndOnlyForTheirOwner() throws Exception {
        User me = support.register("nt-list");
        MockHttpSession session = support.login("nt-list");
        User other = support.register("nt-list-o");
        Notification older = notifications.save(new Notification(me.getId(), 11L, "첫 알림", "설명 1"));
        Notification newer = notifications.save(new Notification(me.getId(), 12L, "둘째 알림", "설명 2"));
        notifications.save(new Notification(other.getId(), 13L, "남의 알림", "설명 3"));

        mvc.perform(get("/api/me/notifications").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(newer.getId().toString()))
                .andExpect(jsonPath("$[0].postId").value("12"))
                .andExpect(jsonPath("$[0].title").value("둘째 알림"))
                .andExpect(jsonPath("$[0].description").value("설명 2"))
                .andExpect(jsonPath("$[0].read").value(false))
                .andExpect(jsonPath("$[0].createdAt").exists())
                .andExpect(jsonPath("$[1].id").value(older.getId().toString()));
        mvc.perform(get("/api/me/notifications")).andExpect(status().isUnauthorized());
    }

    @Test
    void markingReadIsIdempotentAndLimitedToTheOwner() throws Exception {
        User me = support.register("nt-read");
        MockHttpSession session = support.login("nt-read");
        MockHttpSession stranger = support.registerAndLogin("nt-read-o");
        Notification target = notifications.save(new Notification(me.getId(), 21L, "알림", "설명"));
        String url = "/api/me/notifications/" + target.getId() + "/read";

        mvc.perform(support.signed(stranger, patch(url))).andExpect(status().isNotFound());
        mvc.perform(get("/api/me/notifications").session(session)).andExpect(jsonPath("$[0].read").value(false));

        mvc.perform(support.signed(session, patch(url))).andExpect(status().isNoContent());
        mvc.perform(support.signed(session, patch(url))).andExpect(status().isNoContent());
        mvc.perform(get("/api/me/notifications").session(session)).andExpect(jsonPath("$[0].read").value(true));

        mvc.perform(support.signed(session, patch("/api/me/notifications/999999/read")))
                .andExpect(status().isNotFound());
    }

    private AbstractMockHttpServletRequestBuilder<?> updateSettings(String json) {
        return patch("/api/me/notification-settings").contentType(MediaType.APPLICATION_JSON).content(json);
    }
}
