package com.gdg.backend;

import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostRepository;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class PostApiTest {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;

    @Test
    void foundPostCanBeCreatedReadEditedAndDeletedByItsAuthor() throws Exception {
        MockHttpSession owner = session("post-owner");
        MockHttpSession other = session("post-reader");
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB), "png", buffer);
        byte[] image = buffer.toByteArray();
        var create = multipart("/api/posts").file("image", image);
        var created = mvc.perform(signed(owner, found(create, "지갑")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.zoneLabel").value("zone2"))
                .andExpect(jsonPath("$.time.foundAt").exists()).andReturn().getResponse();
        String id = JsonPath.read(created.getContentAsString(), "$.id");
        String url = "/api/posts/" + id;
        mvc.perform(get(url + "/image")).andExpect(status().isOk()).andExpect(content().bytes(image));
        mvc.perform(get("/api/posts").param("kind", "found").param("zoneLabel", "zone2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(get("/api/posts").param("kind", "lost"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == '" + id + "')]").isEmpty());
        mvc.perform(signed(other, delete(url))).andExpect(status().isForbidden());
        mvc.perform(signed(owner, found(multipart(HttpMethod.PUT, url), "검은 지갑")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrl").value(url + "/image"));
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.title").value("검은 지갑"));
        mvc.perform(signed(owner, delete(url))).andExpect(status().isNoContent());
        mvc.perform(get(url)).andExpect(status().isNotFound());
    }

    @Test
    void lostPostRequiresValidTimesAndSession() throws Exception {
        var form = multipart("/api/posts").param("kind", "lost").param("zoneLabel", "zone1")
                .param("title", "열쇠").param("description", "파란 열쇠고리")
                .param("locationX", "10").param("locationY", "20")
                .param("time", "{\"lastSeenAt\":\"2026-11-19T04:00:00Z\",\"noticedMissingAt\":\"2026-11-19T03:00:00Z\"}");
        mvc.perform(form).andExpect(status().is4xxClientError());
        mvc.perform(signed(session("post-lost"), form)).andExpect(status().isBadRequest());
    }

    @Test
    void coordinatesAreStoredRoundedAndNeverExposed() throws Exception {
        MockHttpSession owner = session("pc-round");

        var created = mvc.perform(signed(owner, found(multipart("/api/posts").file("image", png()),
                        "지갑", "530.255", "725.8")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.locationX").doesNotExist())
                .andExpect(jsonPath("$.locationY").doesNotExist())
                .andReturn().getResponse();
        String id = JsonPath.read(created.getContentAsString(), "$.id");
        Post stored = posts.findById(Long.valueOf(id)).orElseThrow();
        assertThat(stored.getLocationX()).isEqualByComparingTo("530.26");
        assertThat(stored.getLocationY()).isEqualByComparingTo("725.80");
        mvc.perform(get("/api/posts/" + id))
                .andExpect(jsonPath("$.locationX").doesNotExist())
                .andExpect(jsonPath("$.locationY").doesNotExist());

        mvc.perform(signed(owner, found(multipart(HttpMethod.PUT, "/api/posts/" + id).file("image", png()),
                        "지갑", "10", "20")))
                .andExpect(status().isOk());
        Post edited = posts.findById(Long.valueOf(id)).orElseThrow();
        assertThat(edited.getLocationX()).isEqualByComparingTo("10");
        assertThat(edited.getLocationY()).isEqualByComparingTo("20");
    }

    @Test
    void lostPostStoresCoordinates() throws Exception {
        var form = multipart("/api/posts").param("kind", "lost").param("zoneLabel", "zone1")
                .param("title", "열쇠").param("description", "파란 열쇠고리")
                .param("locationX", "1252").param("locationY", "0")
                .param("time", "{\"lastSeenAt\":\"2026-11-19T03:00:00Z\",\"noticedMissingAt\":\"2026-11-19T04:00:00Z\"}");

        var created = mvc.perform(signed(session("pc-lost"), form))
                .andExpect(status().isCreated()).andReturn().getResponse();
        String id = JsonPath.read(created.getContentAsString(), "$.id");
        Post stored = posts.findById(Long.valueOf(id)).orElseThrow();
        assertThat(stored.getLocationX()).isEqualByComparingTo("1252");
        assertThat(stored.getLocationY()).isEqualByComparingTo("0");
    }

    @Test
    void coordinatesAreRequiredAndMustBeInsideTheMap() throws Exception {
        MockHttpSession owner = session("pc-bad");
        byte[] image = png();

        mvc.perform(signed(owner, found(multipart("/api/posts").file("image", image), "지갑", null, "20")))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(owner, found(multipart("/api/posts").file("image", image), "지갑", "10", null)))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(owner, found(multipart("/api/posts").file("image", image), "지갑", "-0.01", "20")))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(owner, found(multipart("/api/posts").file("image", image), "지갑", "1252.01", "20")))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(owner, found(multipart("/api/posts").file("image", image), "지갑", "10", "1298.01")))
                .andExpect(status().isBadRequest());

        var created = mvc.perform(signed(owner, found(multipart("/api/posts").file("image", image),
                        "지갑", "10", "20")))
                .andExpect(status().isCreated()).andReturn().getResponse();
        String id = JsonPath.read(created.getContentAsString(), "$.id");
        mvc.perform(signed(owner, found(multipart(HttpMethod.PUT, "/api/posts/" + id), "지갑", null, null)))
                .andExpect(status().isBadRequest());
        Post unchanged = posts.findById(Long.valueOf(id)).orElseThrow();
        assertThat(unchanged.getLocationX()).isEqualByComparingTo("10");
        assertThat(unchanged.getLocationY()).isEqualByComparingTo("20");
    }

    @Test
    void itemNameIsLimitedToWhatTheAiServerAccepts() throws Exception {
        MockHttpSession owner = session("pc-name");
        byte[] image = png();

        mvc.perform(signed(owner, found(multipart("/api/posts").file("image", image), "가".repeat(101))))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(owner, found(multipart("/api/posts").file("image", image), "가".repeat(100))))
                .andExpect(status().isCreated());
    }

    private byte[] png() throws Exception {
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "png", buffer);
        return buffer.toByteArray();
    }

    private AbstractMockHttpServletRequestBuilder<?> found(AbstractMockHttpServletRequestBuilder<?> form, String title) {
        return found(form, title, "530.25", "725.81");
    }

    private AbstractMockHttpServletRequestBuilder<?> found(AbstractMockHttpServletRequestBuilder<?> form, String title,
                                                           String x, String y) {
        form.param("kind", "found").param("title", title).param("zoneLabel", "zone2")
                .param("time", "{\"foundAt\":\"2026-11-19T05:00:00Z\"}");
        if (x != null) form.param("locationX", x);
        if (y != null) form.param("locationY", y);
        return form;
    }

    private MockHttpSession session(String subject) {
        users.save(User.fromGoogle(subject + "@example.com", subject, subject));
        var principal = new DefaultOidcUser(List.of(), OidcIdToken.withTokenValue("test").subject(subject).build());
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of());
        var session = new MockHttpSession();
        session.setAttribute(SPRING_SECURITY_CONTEXT_KEY, new SecurityContextImpl(authentication));
        return session;
    }

    private AbstractMockHttpServletRequestBuilder<?> signed(MockHttpSession session, AbstractMockHttpServletRequestBuilder<?> request)
            throws Exception {
        String csrf = mvc.perform(get("/csrf").session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String header = JsonPath.read(csrf, "$.headerName");
        String token = JsonPath.read(csrf, "$.token");
        return request.session(session).header(header, token);
    }
}
