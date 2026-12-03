package com.gdg.backend;

import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/** API 테스트 공용 도우미. 사용자 이름은 닉네임 길이 제한(12자) 안에서 테스트마다 서로 달라야 한다. */
final class ApiTestSupport {

    private final MockMvc mvc;
    private final UserRepository users;

    ApiTestSupport(MockMvc mvc, UserRepository users) {
        this.mvc = mvc;
        this.users = users;
    }

    User register(String subject) {
        return users.save(User.fromGoogle(subject + "@example.com", subject, subject));
    }

    MockHttpSession login(String subject) {
        var principal = new DefaultOidcUser(List.of(), OidcIdToken.withTokenValue("test").subject(subject).build());
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of());
        var session = new MockHttpSession();
        session.setAttribute(SPRING_SECURITY_CONTEXT_KEY, new SecurityContextImpl(authentication));
        return session;
    }

    /** 사용자를 만들고 로그인된 세션을 돌려준다. */
    MockHttpSession registerAndLogin(String subject) {
        register(subject);
        return login(subject);
    }

    /** subject 사용자가 게시글 작성자에게 채팅을 건다. 완료 처리의 상대방은 이렇게 대화한 사람이어야 한다. */
    void openChat(String subject, String postId) throws Exception {
        mvc.perform(signed(login(subject), post("/api/chatrooms")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"postId\":" + postId + "}")))
                .andExpect(status().is2xxSuccessful());
    }

    AbstractMockHttpServletRequestBuilder<?> signed(MockHttpSession session,
                                                    AbstractMockHttpServletRequestBuilder<?> request)
            throws Exception {
        String csrf = mvc.perform(get("/csrf").session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String header = JsonPath.read(csrf, "$.headerName");
        String token = JsonPath.read(csrf, "$.token");
        return request.session(session).header(header, token);
    }

    static byte[] png() throws Exception {
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "png", buffer);
        return buffer.toByteArray();
    }
}
