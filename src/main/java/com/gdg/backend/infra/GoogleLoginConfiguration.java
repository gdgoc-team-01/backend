package com.gdg.backend.infra;

import com.gdg.backend.application.LoginService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

@Configuration(proxyBeanMethods = false)
class GoogleLoginConfiguration {

    @Bean
    SecurityFilterChain googleLoginFilterChain(HttpSecurity http,
                                               ObjectProvider<ClientRegistrationRepository> clients,
                                               LoginService accounts, MobileLoginController mobile) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        var updateUser = paths.matcher(HttpMethod.PATCH, "/users/{id}");
        var deleteUser = paths.matcher(HttpMethod.DELETE, "/users/{id}");
        http.securityMatcher(new OrRequestMatcher(
                        paths.matcher("/oauth2/authorization/google"), paths.matcher("/login/oauth2/code/google"),
                        paths.matcher("/login/success"), paths.matcher("/login/failed"),
                        paths.matcher("/me"), paths.matcher("/csrf"), paths.matcher("/logout"),
                        paths.matcher("/api/posts/**"), paths.matcher("/api/chatrooms/**"),
                        paths.matcher("/api/matches/**"), paths.matcher("/api/matching/**"),
                        paths.matcher("/api/me/**"), paths.matcher("/api/auth/**"), updateUser, deleteUser))
                .csrf(csrf -> csrf.ignoringRequestMatchers(paths.matcher(HttpMethod.POST, "/api/auth/mobile/session")))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.GET, "/api/auth/mobile/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/mobile/session").permitAll()
                        .requestMatchers("/login/success", "/me", "/csrf").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/posts/**").permitAll()
                        .requestMatchers("/api/posts/**", "/api/chatrooms/**", "/api/matches/**",
                                "/api/matching/**", "/api/me/**", "/api/auth/**").authenticated()
                        .requestMatchers(updateUser, deleteUser).authenticated()
                        .anyRequest().permitAll())
                .logout(logout -> logout
                        .logoutRequestMatcher(new OrRequestMatcher(
                                paths.matcher(HttpMethod.POST, "/logout"),
                                paths.matcher(HttpMethod.POST, "/api/auth/logout")))
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));

        ClientRegistrationRepository registrations = clients.getIfAvailable();
        if (registrations != null) {
            OidcUserService oidcUsers = new OidcUserService();
            var authorizationRequests = new DefaultOAuth2AuthorizationRequestResolver(
                    registrations, "/oauth2/authorization");
            authorizationRequests.setAuthorizationRequestCustomizer(request -> request
                    .additionalParameters(parameters -> parameters.put("prompt", "select_account")));
            http.oauth2Login(login -> login
                    .successHandler(mobile::success)
                    .failureHandler((request, response, failure) -> mobile.failure(request, response))
                    .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(authorizationRequests))
                    .userInfoEndpoint(endpoint -> endpoint.oidcUserService(request -> {
                        var principal = oidcUsers.loadUser(request);
                        accounts.register(request.getIdToken());
                        return principal;
                    })));
        }

        return http.build();
    }
}
