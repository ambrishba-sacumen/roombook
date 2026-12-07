package com.sacumen.roombook.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * HTTP Basic authentication for the API. Stateless: credentials go with every request, no session or cookie,
 * so CSRF protection is not needed.
 *
 * <p>401 and 403 are raised in the security filter chain, before Spring MVC. They are handed to MVC's
 * exception resolvers, so {@code GlobalExceptionHandler} writes them as ProblemDetail like every other error.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    /** Realm named in the WWW-Authenticate challenge of a 401. */
    public static final String REALM = "RoomBook";

    @Bean
    public SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        // Probes and API docs.
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        // Room management.
                        .requestMatchers(HttpMethod.POST, "/rooms").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/rooms/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/rooms/*/deactivate").hasRole("ADMIN")
                        // Everything else, including /actuator/info. ADMIN implies USER (see roleHierarchy).
                        .anyRequest().hasRole("USER"))
                .httpBasic(basic -> basic.authenticationEntryPoint(
                        (request, response, ex) -> resolve(exceptionResolver, request, response, ex, 401)))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(
                                (request, response, ex) -> resolve(exceptionResolver, request, response, ex, 401))
                        .accessDeniedHandler(
                                (request, response, ex) -> resolve(exceptionResolver, request, response, ex, 403)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }

    @Bean
    public static RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.withDefaultRolePrefix().role("ADMIN").implies("USER").build();
    }

    /** Lets the @RestControllerAdvice write the error; falls back to a bare status if nothing handled it. */
    private static void resolve(HandlerExceptionResolver resolver, HttpServletRequest request,
                                HttpServletResponse response, Exception ex, int fallbackStatus) throws IOException {
        if (resolver.resolveException(request, response, null, ex) == null && !response.isCommitted()) {
            response.sendError(fallbackStatus);
        }
    }
}
