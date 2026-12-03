package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.gdg.backend.application.AiCalls;
import com.gdg.backend.application.AiServerUnavailableException;
import com.gdg.backend.infra.ai.AiServerClient;
import com.gdg.backend.infra.ai.dto.AiLocation;
import com.gdg.backend.infra.ai.dto.FoundMatchRequest;
import com.gdg.backend.infra.ai.dto.LostEmbedRequest;
import com.gdg.backend.infra.ai.dto.LostMatchRequest;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** AI 서버(FastAPI) 명세에 맞는 요청을 보내고 응답을 읽는지 실제 직렬화 결과로 확인한다. */
class AiServerClientTest {

    private static final Pattern PART_NAME = Pattern.compile("form-data; name=\"([^\"]+)\"");

    private MockRestServiceServer server;
    private AiServerClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://ai.test");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new AiServerClient(builder.build());
    }

    @Test
    void lostMatchSendsOnlySpecFieldsAsKstMinutes() {
        server.expect(requestTo("http://ai.test/ai/match/lost")).andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(request -> assertThat(jsonBody(request).keySet()).containsExactlyInAnyOrder(
                        "item_name", "description", "last_seen_at", "noticed_missing_at", "location"))
                .andExpect(jsonPath("$.item_name").value("에어팟 프로"))
                .andExpect(jsonPath("$.description").value("흰색 케이스"))
                .andExpect(jsonPath("$.last_seen_at").value("2026-11-17T13:00:00+09:00"))
                .andExpect(jsonPath("$.noticed_missing_at").value("2026-11-17T15:00:00+09:00"))
                .andExpect(request -> assertThat(jsonBody(request).get("location"))
                        .isEqualTo(Map.of("x", 530.25, "y", 725.81)))
                .andRespond(withSuccess("{\"matches\":[{\"post_id\":103,\"score\":0.91}]}",
                        MediaType.APPLICATION_JSON));

        var response = client.matchLost(new LostMatchRequest("에어팟 프로", "흰색 케이스",
                OffsetDateTime.parse("2026-11-17T04:00:00Z"), OffsetDateTime.parse("2026-11-17T06:00:00Z"),
                new AiLocation(new BigDecimal("530.25"), new BigDecimal("725.81"))));

        server.verify();
        assertThat(response.matches()).hasSize(1);
        assertThat(response.matches().getFirst().postId()).isEqualTo(103L);
        assertThat(response.matches().getFirst().score()).isEqualTo(0.91);
    }

    @Test
    void lostMatchDropsSecondsAndConvertsToKst() {
        server.expect(requestTo("http://ai.test/ai/match/lost"))
                .andExpect(jsonPath("$.last_seen_at").value("2026-11-18T03:00:00+09:00"))
                .andExpect(jsonPath("$.noticed_missing_at").value("2026-11-18T08:30:00+09:00"))
                .andRespond(withSuccess("{\"matches\":[]}", MediaType.APPLICATION_JSON));

        var response = client.matchLost(new LostMatchRequest("지갑", "검정",
                OffsetDateTime.parse("2026-11-17T13:00:45.123-05:00"),
                OffsetDateTime.parse("2026-11-17T18:30:59-05:00"),
                new AiLocation(BigDecimal.ZERO, BigDecimal.ONE)));

        server.verify();
        assertThat(response.matches()).isEmpty();
    }

    @Test
    void foundMatchSendsOnlySpecPartsAndOmitsMissingDescription() {
        server.expect(requestTo("http://ai.test/ai/match/found")).andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(request -> {
                    String body = bodyText(request);
                    assertThat(partNames(body)).containsExactlyInAnyOrder(
                            "item_name", "image", "found_at", "location_x", "location_y");
                    assertThat(body).contains("2026-11-17T14:00:00+09:00", "530.25", "725.81");
                })
                .andRespond(withSuccess("{\"matches\":[{\"post_id\":7,\"score\":0.5}]}", MediaType.APPLICATION_JSON));

        var response = client.matchFound(new FoundMatchRequest("에어팟 프로", null, image(),
                OffsetDateTime.parse("2026-11-17T05:00:00Z"),
                new AiLocation(new BigDecimal("530.25"), new BigDecimal("725.81"))));

        server.verify();
        assertThat(response.matches().getFirst().postId()).isEqualTo(7L);
    }

    @Test
    void foundMatchIncludesDescriptionWhenPresent() {
        server.expect(requestTo("http://ai.test/ai/match/found"))
                .andExpect(request -> assertThat(partNames(bodyText(request))).containsExactlyInAnyOrder(
                        "item_name", "description", "image", "found_at", "location_x", "location_y"))
                .andRespond(withSuccess("{\"matches\":[]}", MediaType.APPLICATION_JSON));

        client.matchFound(new FoundMatchRequest("에어팟 프로", "흰색 케이스", image(),
                OffsetDateTime.parse("2026-11-17T05:00:00Z"),
                new AiLocation(BigDecimal.TEN, BigDecimal.TEN)));

        server.verify();
    }

    @Test
    void anEmptyUpstreamMatchResponseIsReportedAsServiceUnavailable() {
        server.expect(requestTo("http://ai.test/ai/match/found")).andRespond(withSuccess());
        var request = new FoundMatchRequest("지갑", null, image(),
                OffsetDateTime.parse("2026-11-17T05:00:00Z"),
                new AiLocation(BigDecimal.ZERO, BigDecimal.ONE));

        assertThatThrownBy(() -> AiCalls.translate(() -> client.matchFound(request)))
                .isInstanceOf(AiServerUnavailableException.class);
        server.verify();
    }

    /** 503 메시지에 사유를 붙여 서버 로그 없이도 원인(타임아웃·연결·AI 오류 코드)을 구분할 수 있다. */
    @Test
    void unavailableMessagesNameTheReason() {
        assertThatThrownBy(() -> AiCalls.translate(() -> {
            throw new org.springframework.web.client.ResourceAccessException("t", new java.net.SocketTimeoutException());
        })).isInstanceOf(AiServerUnavailableException.class).hasMessageContaining("응답 시간 초과");
        assertThatThrownBy(() -> AiCalls.translate(() -> {
            throw new org.springframework.web.client.ResourceAccessException("c", new java.net.ConnectException());
        })).hasMessageContaining("AI 서버 연결 실패");
        assertThatThrownBy(() -> AiCalls.translate(() -> {
            throw org.springframework.web.client.HttpServerErrorException.create(
                    org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR, "e", null, null, null);
        })).isInstanceOf(AiServerUnavailableException.class).hasMessageContaining("AI 서버 오류 500");
    }

    @Test
    void lostEmbeddingSendsOnlyNameAndDescriptionAndReadsCategory() {
        server.expect(requestTo("http://ai.test/ai/embed/lost")).andExpect(method(POST))
                .andExpect(request -> assertThat(jsonBody(request).keySet())
                        .containsExactlyInAnyOrder("item_name", "description"))
                .andRespond(withSuccess(embeddingJson("EARPHONES"), MediaType.APPLICATION_JSON));

        var response = client.embedLost(new LostEmbedRequest("에어팟 프로", "흰색 케이스"));

        server.verify();
        assertThat(response.embedding()).hasSize(768);
        assertThat(response.category()).isEqualTo("EARPHONES");
    }

    @Test
    void foundEmbeddingSendsOnlyTheImageAndReadsCategory() {
        server.expect(requestTo("http://ai.test/ai/embed/found")).andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(request -> assertThat(partNames(bodyText(request))).containsExactly("image"))
                .andRespond(withSuccess(embeddingJson("OTHER"), MediaType.APPLICATION_JSON));

        var response = client.embedFound(new ByteArrayResource("fake-image".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return "image";
            }
        }, MediaType.IMAGE_PNG);

        server.verify();
        assertThat(response.embedding()).hasSize(768);
        assertThat(response.category()).isEqualTo("OTHER");
    }

    @Test
    void maskSendsOnlyTheImageAndReturnsTheJpegBytes() {
        byte[] masked = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0x01, 0x02};
        server.expect(requestTo("http://ai.test/ai/mask")).andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(request -> assertThat(partNames(bodyText(request))).containsExactly("image"))
                .andRespond(withSuccess(masked, MediaType.IMAGE_JPEG));

        byte[] response = client.mask(new ByteArrayResource("fake-image".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return "image";
            }
        }, MediaType.IMAGE_PNG);

        server.verify();
        assertThat(response).isEqualTo(masked);
    }

    private static MockMultipartFile image() {
        return new MockMultipartFile("image", "photo.png", "image/png", "fake-image".getBytes(StandardCharsets.UTF_8));
    }

    private static String embeddingJson(String category) {
        String vector = IntStream.range(0, 768).mapToObj(i -> "0.01").collect(Collectors.joining(","));
        return "{\"embedding\":[" + vector + "],\"category\":\"" + category + "\"}";
    }

    private static String bodyText(ClientHttpRequest request) {
        return ((MockClientHttpRequest) request).getBodyAsString(StandardCharsets.UTF_8);
    }

    private static Map<String, Object> jsonBody(ClientHttpRequest request) {
        return JsonPath.read(bodyText(request), "$");
    }

    private static List<String> partNames(String multipartBody) {
        var names = new ArrayList<String>();
        var matcher = PART_NAME.matcher(multipartBody);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }
}
