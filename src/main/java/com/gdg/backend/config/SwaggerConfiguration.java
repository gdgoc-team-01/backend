package com.gdg.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

@Configuration(proxyBeanMethods = false)
public class SwaggerConfiguration {

    public static final String SESSION_AUTH = "sessionAuth";

    @Bean
    OpenAPI backendOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("GDGoC Team 01 API")
                        .description("분실물 게시글, 사용자, 채팅 API 명세")
                        .version("v1"))
                .components(new Components()
                        .addSecuritySchemes(SESSION_AUTH, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("JSESSIONID")
                                .description("Google 로그인 후 발급되는 세션 쿠키")))
                .paths(securityPaths());
    }

    @Bean
    OperationCustomizer csrfTokenHeader() {
        return (operation, handlerMethod) -> {
            var method = handlerMethod.getMethod();
            boolean changesState = AnnotatedElementUtils.hasAnnotation(method, PostMapping.class)
                    || AnnotatedElementUtils.hasAnnotation(method, PutMapping.class)
                    || AnnotatedElementUtils.hasAnnotation(method, PatchMapping.class)
                    || AnnotatedElementUtils.hasAnnotation(method, DeleteMapping.class);
            if (changesState) {
                operation.addParametersItem(csrfParameter());
            }
            return operation;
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
                .addSecurityItem(new SecurityRequirement().addList(SESSION_AUTH))
                .addParametersItem(csrfParameter())
                .responses(new ApiResponses()
                        .addApiResponse("204", new ApiResponse().description("로그아웃 성공"))
                        .addApiResponse("401", new ApiResponse().description("로그인 필요")));

        return new Paths()
                .addPathItem("/oauth2/authorization/google", new PathItem().get(googleLogin))
                .addPathItem("/logout", new PathItem().post(logout));
    }

    private Parameter csrfParameter() {
        return new Parameter()
                .in("header")
                .name("X-CSRF-TOKEN")
                .description("GET /csrf 응답의 token 값")
                .required(true);
    }
}
