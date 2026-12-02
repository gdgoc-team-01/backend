package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.post.PostRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** 마스킹이 켜져 있는데 AI 서버가 설정되지 않은 환경(예: 운영 설정 누락)에서는 사진을 가리지 않고 공개하지 않는다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@TestPropertySource(properties = "ai.mask.enabled=true")
class ImageMaskingWithoutAiServerTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;

    @Test
    void foundPostWithPhotoIsRejectedInsteadOfPublishingAnUnmaskedPhoto() throws Exception {
        var support = new ApiTestSupport(mvc, users);
        var owner = support.registerAndLogin("mk-noai");
        long before = posts.count();

        mvc.perform(support.signed(owner, multipart("/api/posts").file("image", ApiTestSupport.png())
                        .param("kind", "found").param("title", "지갑").param("zoneLabel", "zone1")
                        .param("locationX", "10").param("locationY", "20")
                        .param("time", "{\"foundAt\":\"2026-11-19T05:00:00Z\"}")))
                .andExpect(status().isServiceUnavailable());

        assertThat(posts.count()).isEqualTo(before);
    }
}
