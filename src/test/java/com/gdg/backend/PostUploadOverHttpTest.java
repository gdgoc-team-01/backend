package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;

import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.HttpSession;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 실제 HTTP(톰캣)로 multipart를 보내 앱이 사진 크기와 구역만 있는 요청을 어떻게 처리하는지 확인한다.
 * MockMvc는 multipart 크기 제한을 적용하지 않아서, 휴대폰 사진(수 MB)으로 나던 500을 재현하려면 실제 서버가 필요하다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.shutdown=immediate")
@ActiveProfiles("local")
@Import(PostUploadOverHttpTest.TestLogin.class)
class PostUploadOverHttpTest {

    private static final String LOST_TIME =
            "{\"lastSeenAt\":\"2026-11-19T03:00:00Z\",\"noticedMissingAt\":\"2026-11-19T04:00:00Z\"}";

    @LocalServerPort int port;
    @Autowired UserRepository users;

    @TestComponent
    @RestController
    static class TestLogin {
        @GetMapping("/test/upload-login")
        String login(HttpSession session, @RequestParam String subject) {
            var user = new DefaultOidcUser(List.of(), OidcIdToken.withTokenValue("test").subject(subject).build());
            session.setAttribute(SPRING_SECURITY_CONTEXT_KEY, new SecurityContextImpl(
                    UsernamePasswordAuthenticationToken.authenticated(user, null, List.of())));
            return "ok";
        }
    }

    @Test
    void lostPostWithOnlyAZoneIsCreated() throws Exception {
        var client = login("up-zone");

        var response = post(client, "/api/posts", lostFields(), null);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat((String) JsonPath.read(response.body(), "$.zoneLabel")).isEqualTo("zone1");
    }

    @Test
    void phoneSizedPhotoIsAcceptedForPostAndMaskPreview() throws Exception {
        var client = login("up-photo");
        byte[] photo = noisyPng(900);
        assertThat(photo.length).isGreaterThan(2 * 1024 * 1024);

        var created = post(client, "/api/posts", lostFields(), photo);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);

        var preview = post(client, "/api/posts/images/mask", List.of(), photo);
        assertThat(preview.statusCode()).as(preview.body()).isEqualTo(200);
    }

    @Test
    void tooLargeUploadIsRejectedWithA413InsteadOfA500() throws Exception {
        var client = login("up-huge");
        byte[] huge = new byte[11 * 1024 * 1024];
        huge[0] = (byte) 0x89;

        var response = post(client, "/api/posts/images/mask", List.of(), huge);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
        assertThat(response.body()).contains("10MB");
    }

    /** 앱에서 Content-Type을 직접 지정하면 boundary가 빠진 multipart가 온다. 서버 오류(500)가 아니라 400이어야 한다. */
    @Test
    void multipartWithoutBoundaryIsABadRequest() throws Exception {
        var client = login("up-nobound");
        String csrf = client.send(request("/csrf").GET().build(), HttpResponse.BodyHandlers.ofString()).body();

        for (String path : List.of("/api/posts", "/api/posts/images/mask")) {
            var response = client.send(request(path)
                    .header("Content-Type", "multipart/form-data")
                    .header(JsonPath.read(csrf, "$.headerName"), JsonPath.<String>read(csrf, "$.token"))
                    .POST(HttpRequest.BodyPublishers.ofString("kind=lost"))
                    .build(), HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).as(path + " " + response.body()).isEqualTo(400);
            assertThat(response.body()).contains("Content-Type");
        }
    }

    private List<String[]> lostFields() {
        return List.of(new String[] {"kind", "lost"}, new String[] {"title", "지갑"},
                new String[] {"zoneLabel", "zone1"}, new String[] {"description", "검정 지갑"},
                new String[] {"time", LOST_TIME});
    }

    private HttpClient login(String subject) throws Exception {
        users.save(User.fromGoogle(subject + "@example.com", subject, subject));
        var client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        assertThat(client.send(request("/test/upload-login?subject=" + subject).GET().build(),
                HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        return client;
    }

    private HttpResponse<String> post(HttpClient client, String path, List<String[]> fields, byte[] image)
            throws Exception {
        String csrf = client.send(request("/csrf").GET().build(), HttpResponse.BodyHandlers.ofString()).body();
        String boundary = "----test" + UUID.randomUUID();
        var body = new ByteArrayOutputStream();
        for (String[] field : fields) {
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + field[0] + "\"\r\n\r\n"
                    + field[1] + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        if (image != null) {
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"image\"; filename=\"photo.png\""
                    + "\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(image);
            body.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        var request = request(path)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header(JsonPath.read(csrf, "$.headerName"), JsonPath.<String>read(csrf, "$.token"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(Duration.ofSeconds(20));
    }

    /** 압축이 거의 안 되는 무작위 PNG. 휴대폰 사진처럼 수 MB 크기를 만든다. */
    private static byte[] noisyPng(int size) throws Exception {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        var random = new Random(42);
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                image.setRGB(x, y, random.nextInt(0xFFFFFF));
            }
        }
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(image, "png", buffer);
        return buffer.toByteArray();
    }
}
