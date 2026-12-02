package com.gdg.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.webmvc.ui.SwaggerIndexPageTransformer;
import org.springdoc.webmvc.ui.SwaggerIndexTransformer;
import org.springdoc.webmvc.ui.SwaggerWelcomeCommon;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Configuration(proxyBeanMethods = false)
public class SwaggerConfiguration {

    public static final String SESSION_AUTH = "sessionAuth";
    public static final String CSRF_AUTH = "csrfAuth";

    @Bean
    OpenAPI backendOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("GDGoC Team 01 API")
                        .description("분실물 게시글, 사용자, 채팅 API 명세. "
                                + "같은 브라우저에서 [Google 로그인](/oauth2/authorization/google)을 완료한 뒤 사용하세요. "
                                + "세션 쿠키는 브라우저가 전송하며, Swagger UI는 상태 변경 요청 전에 "
                                + "GET /csrf로 토큰을 발급받아 헤더에 자동으로 넣습니다. Authorize에 직접 입력할 필요가 없습니다.")
                        .version("v1"))
                .components(new Components()
                        .addSecuritySchemes(SESSION_AUTH, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("JSESSIONID")
                                .description("Google 로그인 후 발급되는 세션 쿠키. 같은 브라우저에서 자동 전송됩니다."))
                        .addSecuritySchemes(CSRF_AUTH, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("X-CSRF-TOKEN")
                                .description("상태 변경 요청에 필수. Swagger UI는 GET /csrf에서 자동 발급하여 전송합니다. "
                                        + "외부 클라이언트는 같은 세션의 /csrf 응답 token을 전달하세요.")))
                .paths(securityPaths());
    }

    @Bean
    OperationCustomizer csrfSecurityRequirement() {
        return (operation, handlerMethod) -> {
            var method = handlerMethod.getMethod();
            boolean changesState = AnnotatedElementUtils.hasAnnotation(method, PostMapping.class)
                    || AnnotatedElementUtils.hasAnnotation(method, PutMapping.class)
                    || AnnotatedElementUtils.hasAnnotation(method, PatchMapping.class)
                    || AnnotatedElementUtils.hasAnnotation(method, DeleteMapping.class);
            if (changesState) {
                if (operation.getSecurity() == null || operation.getSecurity().isEmpty()) {
                    operation.addSecurityItem(new SecurityRequirement().addList(CSRF_AUTH));
                } else {
                    operation.getSecurity().forEach(requirement -> requirement.addList(CSRF_AUTH));
                }
            }
            return operation;
        };
    }

    @Bean
    SwaggerIndexTransformer swaggerIndexTransformer(SwaggerUiConfigProperties uiConfig,
                                                    SwaggerUiOAuthProperties oauthConfig,
                                                    SwaggerWelcomeCommon welcome,
                                                    ObjectMapperProvider objectMapperProvider) throws IOException {
        String interceptor = new ClassPathResource("swagger-ui/csrf-request-interceptor.js")
                .getContentAsString(StandardCharsets.UTF_8).strip();
        return new SwaggerIndexPageTransformer(uiConfig, oauthConfig, welcome, objectMapperProvider) {
            @Override
            protected String addCSRF(String html) {
                return html.replace("presets: [", "requestInterceptor: " + interceptor + ",\n    presets: [");
            }
        };
    }

    private Paths securityPaths() {
        Operation googleLogin = new Operation()
                .addTagsItem("Authentication")
                .summary("Google 로그인 시작")
                .description("Google OAuth 2.0 인증 페이지로 리다이렉트합니다.")
                .responses(new ApiResponses()
                        .addApiResponse("302", new ApiResponse().description("Google 로그인 페이지로 이동")));

        Operation logout = new Operation()
                .addTagsItem("Authentication")
                .summary("로그아웃")
                .addSecurityItem(new SecurityRequirement().addList(SESSION_AUTH).addList(CSRF_AUTH))
                .responses(new ApiResponses()
                        .addApiResponse("204", new ApiResponse().description("로그아웃 성공"))
                        .addApiResponse("401", new ApiResponse().description("로그인 필요")));

        return new Paths()
                .addPathItem("/oauth2/authorization/google", new PathItem().get(googleLogin))
                .addPathItem("/logout", new PathItem().post(logout));
    }
}
