package com.gdg.backend;

import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostType;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.HttpSession;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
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
import org.springframework.web.bind.annotation.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.shutdown=immediate")
@ActiveProfiles("local")
@Import(ChatMessageApiTest.TestLogin.class)
class ChatMessageApiTest {
    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;

    @TestComponent
    @RestController
    static class TestLogin {
        @GetMapping("/test/chat-login")
        String login(HttpSession session, @RequestParam String subject) {
            var user = new DefaultOidcUser(List.of(), OidcIdToken.withTokenValue("test").subject(subject).build());
            session.setAttribute(SPRING_SECURITY_CONTEXT_KEY, new SecurityContextImpl(
                    UsernamePasswordAuthenticationToken.authenticated(user, null, List.of())));
            return "ok";
        }
    }

    @Test
    @Timeout(30)
    void participantReceivesCommittedMessageOverHttp() throws Exception {
        var author = users.save(User.fromGoogle("stream-a@example.com", "수신자", "stream-a"));
        var requester = users.save(User.fromGoogle("stream-b@example.com", "송신자", "stream-b"));
        users.save(User.fromGoogle("stream-c@example.com", "외부인", "stream-c"));
        var post = new Post(author.getId(), PostType.LOST);
        var now = OffsetDateTime.now();
        post.edit("열쇠", "zone1", new BigDecimal("100"), new BigDecimal("200"), "열쇠입니다", now, now, null, null);
        Long postId = posts.save(post).getId();
        try (var reader = login("stream-a"); var sender = login("stream-b"); var outsider = login("stream-c")) {
            String csrf = get(sender, "/csrf").body();
            String header = JsonPath.read(csrf, "$.headerName");
            String token = JsonPath.read(csrf, "$.token");
            var open = request("/api/chatrooms").header(header, token).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"postId\":\"" + postId + "\"}")).build();
            var opened = sender.send(open, HttpResponse.BodyHandlers.ofString());
            assertThat(opened.statusCode()).isEqualTo(201);
            String roomId = JsonPath.read(opened.body(), "$.id");
            String base = "/api/chatrooms/" + roomId;
            assertThat(sender.send(open, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
            assertThat(get(outsider, base + "/events").statusCode()).isEqualTo(404);
            assertThat(get(outsider, base + "/messages").statusCode()).isEqualTo(404);
            var response = reader.send(request(base + "/events").GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            try (var lines = new BufferedReader(new InputStreamReader(response.body(), java.nio.charset.StandardCharsets.UTF_8))) {
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(nextEvent(lines)).contains("event:ready");
                var buffer = new java.io.ByteArrayOutputStream();
                javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", buffer);
                var multipart = HttpRequest.BodyPublishers.concat(
                        HttpRequest.BodyPublishers.ofString("--boundary\r\nContent-Disposition: form-data; name=\"image\"; filename=\"pic.png\"\r\nContent-Type: image/png\r\n\r\n"),
                        HttpRequest.BodyPublishers.ofByteArray(buffer.toByteArray()),
                        HttpRequest.BodyPublishers.ofString("\r\n--boundary--\r\n"));
                var uploaded = sender.send(request(base + "/images").header(header, token)
                                .header("Content-Type", "multipart/form-data; boundary=boundary").POST(multipart).build(),
                        HttpResponse.BodyHandlers.ofString());
                assertThat(uploaded.statusCode()).isEqualTo(201);
                String imageUrl = JsonPath.read(uploaded.body(), "$.imageUrl");
                assertThat(get(outsider, imageUrl).statusCode()).isEqualTo(404);
                var image = reader.send(request(imageUrl).build(), HttpResponse.BodyHandlers.ofByteArray());
                assertThat(image.body()).containsExactly(buffer.toByteArray());
                var send = request(base + "/messages").header(header, token).header("Content-Type", "application/json");
                var empty = sender.send(send.POST(HttpRequest.BodyPublishers.ofString("{}")).build(), HttpResponse.BodyHandlers.ofString());
                assertThat(empty.statusCode()).isEqualTo(400);
                var sent = sender.send(send.POST(HttpRequest.BodyPublishers.ofString("{\"messageType\":\"image\",\"imageUrl\":\"" + imageUrl + "\"}")).build(),
                        HttpResponse.BodyHandlers.ofString());
                assertThat(sent.statusCode()).isEqualTo(201);
                String id = JsonPath.read(sent.body(), "$.id");
                assertThat(nextEvent(lines)).contains("event:message", "id:" + id, imageUrl);
                assertThat((String) JsonPath.read(sent.body(), "$.messageType")).isEqualTo("image");
                assertThat((String) JsonPath.read(sent.body(), "$.content")).isEmpty();
                String readerCsrf = get(reader, "/csrf").body();
                assertThat((Integer) JsonPath.read(get(reader, "/api/chatrooms").body(), "$[0].unreadCount")).isOne();
                var read = reader.send(request(base + "/read")
                        .header(header, JsonPath.read(readerCsrf, "$.token").toString())
                        .method("PATCH", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
                assertThat(read.statusCode()).isEqualTo(200);
                assertThat((String) JsonPath.read(read.body(), "$.roomId")).isEqualTo(roomId);
                assertThat((Integer) JsonPath.read(read.body(), "$.unreadCount")).isZero();
                String history = get(reader, base + "/messages").body();
                assertThat((String) JsonPath.read(history, "$[0].id")).isEqualTo(id);
            }
        }
    }

    private String nextEvent(BufferedReader lines) throws Exception {
        StringBuilder event = new StringBuilder();
        String line;
        while ((line = lines.readLine()) != null && !line.isEmpty()) {
            event.append(line).append('\n');
        }
        return event.toString();
    }

    private HttpClient login(String subject) throws Exception {
        var client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        assertThat(get(client, "/test/chat-login?subject=" + subject).statusCode()).isEqualTo(200);
        return client;
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(Duration.ofSeconds(8));
    }
}
