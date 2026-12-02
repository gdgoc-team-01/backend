package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.infra.ai.AiServerClient;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@TestPropertySource(properties = "ai.mask.enabled=true")
class ImageMaskingApiTest {

    private static final String FOUND_TIME = "{\"foundAt\":\"2026-11-19T05:00:00Z\"}";
    private static final String LOST_TIME =
            "{\"lastSeenAt\":\"2026-11-19T03:00:00Z\",\"noticedMissingAt\":\"2026-11-19T04:00:00Z\"}";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired MaskingAiClient ai;
    private ApiTestSupport support;

    @BeforeEach
    void setUp() throws Exception {
        support = new ApiTestSupport(mvc, users);
        ai.reset();
    }

    @Test
    void foundPostStoresOnlyTheMaskedPhoto() throws Exception {
        MockHttpSession owner = support.registerAndLogin("mk-found");
        byte[] original = ApiTestSupport.png();

        String id = createFound(owner, original);

        assertThat(ai.calls).isEqualTo(1);
        assertThat(ai.lastInput).isEqualTo(original);
        mvc.perform(get("/api/posts/" + id + "/image"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/jpeg"))
                .andExpect(content().bytes(ai.result));
    }

    @Test
    void lostPostPhotoIsKeptAsUploaded() throws Exception {
        MockHttpSession owner = support.registerAndLogin("mk-lost");
        byte[] original = ApiTestSupport.png();
        var form = multipart("/api/posts").file("image", original).param("kind", "lost").param("title", "열쇠")
                .param("zoneLabel", "zone1").param("locationX", "10").param("locationY", "20")
                .param("description", "설명").param("time", LOST_TIME);

        var response = mvc.perform(support.signed(owner, form)).andExpect(status().isCreated())
                .andReturn().getResponse();
        String id = JsonPath.read(response.getContentAsString(), "$.id");

        assertThat(ai.calls).isZero();
        mvc.perform(get("/api/posts/" + id + "/image")).andExpect(content().bytes(original));
    }

    @Test
    void updateMasksANewPhotoAndKeepsTheStoredOneOtherwise() throws Exception {
        MockHttpSession owner = support.registerAndLogin("mk-update");
        String id = createFound(owner, ApiTestSupport.png());
        byte[] secondMasked = jpeg(48);
        ai.result = secondMasked;

        mvc.perform(support.signed(owner, foundForm(multipart(HttpMethod.PUT, "/api/posts/" + id))
                        .file("image", ApiTestSupport.png())))
                .andExpect(status().isOk());
        assertThat(ai.calls).isEqualTo(2);
        mvc.perform(get("/api/posts/" + id + "/image")).andExpect(content().bytes(secondMasked));

        mvc.perform(support.signed(owner, foundForm(multipart(HttpMethod.PUT, "/api/posts/" + id))))
                .andExpect(status().isOk());
        assertThat(ai.calls).isEqualTo(2);
        mvc.perform(get("/api/posts/" + id + "/image")).andExpect(content().bytes(secondMasked));
    }

    @Test
    void rejectedUpdatesDoNotCallTheMaskingService() throws Exception {
        MockHttpSession owner = support.registerAndLogin("mk-auth-own");
        MockHttpSession other = support.registerAndLogin("mk-auth-oth");
        String id = createFound(owner, ApiTestSupport.png());
        ai.failure = new ResourceAccessException("timeout");

        mvc.perform(support.signed(other, foundForm(multipart(HttpMethod.PUT, "/api/posts/" + id))
                        .file("image", ApiTestSupport.png())))
                .andExpect(status().isForbidden());
        mvc.perform(support.signed(owner, foundForm(multipart(HttpMethod.PUT, "/api/posts/999999"))
                        .file("image", ApiTestSupport.png())))
                .andExpect(status().isNotFound());

        assertThat(ai.calls).isEqualTo(1);
    }

    @Test
    void aiFailureRejectsTheUploadWithoutCreatingAPost() throws Exception {
        MockHttpSession owner = support.registerAndLogin("mk-fail");
        long before = posts.count();

        for (RuntimeException failure : new RuntimeException[] {
                serverError(HttpStatus.INTERNAL_SERVER_ERROR), serverError(HttpStatus.SERVICE_UNAVAILABLE),
                new ResourceAccessException("timeout")}) {
            ai.failure = failure;
            mvc.perform(support.signed(owner, foundForm(multipart("/api/posts"))
                            .file("image", ApiTestSupport.png())))
                    .andExpect(status().isServiceUnavailable());
        }
        assertThat(posts.count()).isEqualTo(before);
    }

    @Test
    void unusableAiResultsAreNotStored() throws Exception {
        MockHttpSession owner = support.registerAndLogin("mk-bad");
        long before = posts.count();

        for (byte[] unusable : new byte[][] {new byte[0], "not an image".getBytes(), new byte[1_048_577]}) {
            ai.result = unusable;
            mvc.perform(support.signed(owner, foundForm(multipart("/api/posts"))
                            .file("image", ApiTestSupport.png())))
                    .andExpect(status().isServiceUnavailable());
        }
        assertThat(posts.count()).isEqualTo(before);
    }

    @Test
    void aiRejectionOfThePhotoIsReportedAsBadRequest() throws Exception {
        MockHttpSession owner = support.registerAndLogin("mk-reject");
        ai.failure = clientError(HttpStatus.UNSUPPORTED_MEDIA_TYPE);

        mvc.perform(support.signed(owner, foundForm(multipart("/api/posts")).file("image", ApiTestSupport.png())))
                .andExpect(status().isBadRequest());
        ai.failure = clientError(HttpStatus.PAYLOAD_TOO_LARGE);
        mvc.perform(support.signed(owner, foundForm(multipart("/api/posts")).file("image", ApiTestSupport.png())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void previewReturnsTheMaskedPhotoWithoutStoringAnything() throws Exception {
        MockHttpSession owner = support.registerAndLogin("mk-preview");
        byte[] original = ApiTestSupport.png();
        long before = posts.count();

        mvc.perform(support.signed(owner, multipart("/api/posts/images/mask").file("image", original)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/jpeg"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().bytes(ai.result));

        assertThat(ai.lastInput).isEqualTo(original);
        assertThat(posts.count()).isEqualTo(before);
    }

    @Test
    void previewRequiresLoginAndAValidPhoto() throws Exception {
        MockHttpSession owner = support.registerAndLogin("mk-prev-bad");

        mvc.perform(multipart("/api/posts/images/mask").file("image", ApiTestSupport.png()))
                .andExpect(status().is4xxClientError());
        mvc.perform(support.signed(owner, multipart("/api/posts/images/mask")
                        .file("image", "not an image".getBytes())))
                .andExpect(status().isBadRequest());
        mvc.perform(support.signed(owner, multipart("/api/posts/images/mask").file("image", new byte[0])))
                .andExpect(status().isBadRequest());
        mvc.perform(support.signed(owner, multipart("/api/posts/images/mask")))
                .andExpect(status().isBadRequest());
        assertThat(ai.calls).isZero();

        ai.failure = serverError(HttpStatus.INTERNAL_SERVER_ERROR);
        mvc.perform(support.signed(owner, multipart("/api/posts/images/mask").file("image", ApiTestSupport.png())))
                .andExpect(status().isServiceUnavailable());
    }

    private String createFound(MockHttpSession owner, byte[] image) throws Exception {
        var response = mvc.perform(support.signed(owner, foundForm(multipart("/api/posts")).file("image", image)))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return JsonPath.read(response.getContentAsString(), "$.id");
    }

    private MockMultipartHttpServletRequestBuilder foundForm(MockMultipartHttpServletRequestBuilder form) {
        return form.param("kind", "found").param("title", "지갑").param("zoneLabel", "zone1")
                .param("locationX", "10").param("locationY", "20").param("time", FOUND_TIME);
    }

    private static byte[] jpeg(int size) {
        var buffer = new ByteArrayOutputStream();
        try {
            ImageIO.write(new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB), "jpg", buffer);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return buffer.toByteArray();
    }

    private static HttpServerErrorException serverError(HttpStatus status) {
        return HttpServerErrorException.create(status, status.getReasonPhrase(), new HttpHeaders(), new byte[0], null);
    }

    private static HttpClientErrorException clientError(HttpStatus status) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(), new HttpHeaders(), new byte[0], null);
    }

    @TestConfiguration
    static class AiConfiguration {
        @Bean
        MaskingAiClient aiServerClient() {
            return new MaskingAiClient();
        }
    }

    /** 마스킹 호출만 흉내 내는 AI 클라이언트. 입력을 기록하고, 정해 둔 결과나 오류를 돌려준다. */
    static class MaskingAiClient extends AiServerClient {
        int calls;
        byte[] lastInput;
        byte[] result;
        RuntimeException failure;

        MaskingAiClient() {
            super(RestClient.create());
            reset();
        }

        void reset() {
            calls = 0;
            lastInput = null;
            result = jpeg(32);
            failure = null;
        }

        @Override
        public byte[] mask(Resource image, MediaType contentType) {
            calls++;
            try {
                lastInput = image.getContentAsByteArray();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            if (failure != null) {
                throw failure;
            }
            return result;
        }
    }
}
