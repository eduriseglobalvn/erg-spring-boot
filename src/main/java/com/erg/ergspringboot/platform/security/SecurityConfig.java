package com.erg.ergspringboot.platform.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    static final String API_CONTENT_SECURITY_POLICY = "default-src 'none'; frame-ancestors 'none'";

    private final ErgAuthenticationFilter authenticationFilter;
    private final PermissionAuthorizationManager permissions;
    private final SecurityErrorResponseWriter errorWriter;
    private final PrometheusAccessRequestMatcher prometheusAccessRequestMatcher;
    private final ErgAuthProperties authProperties;

    @Autowired(required = false)
    private OidcPrincipalBridgeFilter oidcPrincipalBridgeFilter;

    // Optional so slice tests that build SecurityConfig without the audit module still start.
    @Autowired(required = false)
    private com.erg.ergspringboot.audit.capture.AuditDeniedRecorder auditDeniedRecorder;

    public SecurityConfig(
            ErgAuthenticationFilter authenticationFilter,
            PermissionAuthorizationManager permissions,
            SecurityErrorResponseWriter errorWriter,
            PrometheusAccessRequestMatcher prometheusAccessRequestMatcher,
            ErgAuthProperties authProperties
    ) {
        this.authenticationFilter = authenticationFilter;
        this.permissions = permissions;
        this.errorWriter = errorWriter;
        this.prometheusAccessRequestMatcher = prometheusAccessRequestMatcher;
        this.authProperties = authProperties;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Qualifier("corsConfigurationSource") CorsConfigurationSource corsConfigurationSource
    ) throws Exception {
        http.cors(cors -> cors.configurationSource(corsConfigurationSource));
        if (authProperties.isBffEnabled()) {
            CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
            csrfRepository.setCookiePath("/");
            csrfRepository.setCookieCustomizer(cookie -> cookie
                    .path("/")
                    .secure(true)
                    .sameSite("Lax"));
            http.csrf(csrf -> csrf.csrfTokenRepository(csrfRepository))
                    .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                    .logout(logout -> logout
                            .logoutUrl("/api/v1/auth/logout")
                            .invalidateHttpSession(true)
                            .clearAuthentication(true)
                            .deleteCookies("__Host-erg_session")
                            .logoutSuccessHandler((request, response, authentication) ->
                                    response.setStatus(HttpServletResponse.SC_NO_CONTENT)))
                    .oauth2Login(oauth -> oauth
                            .loginPage("/oauth2/authorization/erg-api")
                            .successHandler((request, response, authentication) -> {
                                Object stored = request.getSession().getAttribute("erg.auth.returnTo");
                                String returnTo = stored instanceof String value
                                        && value.startsWith("/") && !value.startsWith("//") ? value : "/";
                                request.getSession().removeAttribute("erg.auth.returnTo");
                                response.sendRedirect(returnTo);
                            }));
        } else {
            http.csrf(AbstractHttpConfigurer::disable)
                    .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        }

        // JSON API: no document may load anything or be framed. The Scalar docs UI is HTML and is exempt.
        http.headers(headers -> headers.addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                request -> !request.getRequestURI().startsWith("/scalar"),
                new StaticHeadersWriter("Content-Security-Policy", API_CONTENT_SECURITY_POLICY))));

        http.exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, ex) -> {
                            Object failureCode = request.getAttribute(ErgAuthenticationFilter.AUTH_FAILURE_CODE_ATTRIBUTE);
                            boolean sessionReplaced = "AUTH_SESSION_REPLACED".equals(failureCode);
                            errorWriter.write(
                                    request,
                                    response,
                                    401,
                                    sessionReplaced ? "AUTH_SESSION_REPLACED" : "AUTHENTICATION_REQUIRED",
                                    sessionReplaced
                                            ? "This session was replaced by a login on another device"
                                            : "Authentication is required"
                            );
                        })
                        .accessDeniedHandler((request, response, ex) -> {
                            if (auditDeniedRecorder != null) auditDeniedRecorder.record(request);
                            errorWriter.write(request, response, 403, "ACCESS_DENIED", "You do not have permission to access this resource");
                        })
                )
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(prometheusAccessRequestMatcher).permitAll()
                        .requestMatchers(
                                "/api/v1/health", "/api/v1/ready", "/api/health", "/api/ready",
                                "/healthz", "/ready",
                                "/v3/api-docs", "/v3/api-docs/**", "/scalar", "/scalar/**"
                        ).permitAll()
                        .requestMatchers(HttpMethod.POST, "/webhooks/discord", "/webhooks/telegram").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/app-code/exchange"
                        ).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/login", "/oauth2/**", "/login/oauth2/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/graphql").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/roles/**", "/api/v1/permissions/**", "/api/v1/permission-groups/**")
                        .access((auth, context) -> permissions.require("rbac.role.read", auth, context))
                        .requestMatchers(HttpMethod.GET, "/api/v1/rbac/catalog")
                        .access((auth, context) -> permissions.require("rbac.role.read", auth, context))
                        // Access console, read side: switch catalog and roles as switches. Read only for now.
                        .requestMatchers(HttpMethod.GET, "/api/v1/iam/me/access").authenticated()
                        // "Vào hộ tài khoản": only the platform-wide principal starts one. The state and the stop are asked
                        // from inside the entered account, whatever it is, and touch that session alone.
                        .requestMatchers(HttpMethod.GET, "/api/v1/iam/impersonation").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/iam/impersonation/stop").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/iam/impersonation/*")
                        .access((auth, context) -> permissions.require("*", auth, context))
                        .requestMatchers(HttpMethod.GET, "/api/v1/iam/**")
                        .access((auth, context) -> permissions.require("rbac.role.read", auth, context))
                        .requestMatchers("/api/v1/iam/roles", "/api/v1/iam/roles/**", "/api/v1/iam/groups", "/api/v1/iam/groups/**")
                        .access((auth, context) -> permissions.require("rbac.role.manage", auth, context))
                        .requestMatchers("/api/v1/iam/grants", "/api/v1/iam/grants/*")
                        .access((auth, context) -> permissions.require("rbac.role.assign", auth, context))
                        .requestMatchers("/api/v1/iam/**").denyAll()
                        // The use case filters the list to roles within the caller's own permissions.
                        .requestMatchers(HttpMethod.GET, "/api/v1/rbac/assignable-roles").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/users/*/roles/**", "/api/v1/users/*/role-assignments/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("rbac.assignment.read", "rbac.role.assign", "*")))
                        .requestMatchers("/api/v1/users/*/roles/**", "/api/v1/users/*/role-assignments/**", "/api/v1/users/roles/bulk")
                        .access((auth, context) -> permissions.require("rbac.role.assign", auth, context))
                        .requestMatchers(HttpMethod.GET, "/api/v1/users/*/effective-permissions")
                        .access((auth, context) -> permissions.require("rbac.permission.read", auth, context))
                        // Avatar files: random immutable names, loaded by <img> that carries no bearer token.
                        .requestMatchers(HttpMethod.GET, "/api/v1/users/avatars/*").permitAll()
                        // Own avatar: every signed-in account, students included (they may lack profile.self).
                        .requestMatchers(HttpMethod.POST, "/api/v1/users/me/avatar").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/users/me/avatar").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/users/me")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("account.self.read", "profile.self", "*")))
                        // The switches of "Tài khoản của chính mình" decide from here on: profile.self is a baseline every
                        // account holds, so naming it beside one of them would leave the switch without effect.
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/users/me")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("account.self.update", "*")))
                        .requestMatchers(HttpMethod.POST, "/api/v1/users/me/recovery-email/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("account.self.recovery_email.update", "*")))
                        .requestMatchers(HttpMethod.PUT, "/api/v1/users/me/password")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("account.self.password.change", "*")))
                        .requestMatchers(HttpMethod.GET, "/api/v1/users/me/sessions")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("account.self.sessions.read", "*")))
                        // The session of this very request (bootstrap, identity, scope), not the list of devices.
                        .requestMatchers(HttpMethod.GET, "/api/v1/sessions/**", "/api/v1/session/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("account.self.sessions.read", "account.self.read", "profile.self", "*")))
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/users/me/sessions/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("account.self.sessions.read", "*")))
                        // Onboarding is a self-service action; /api/v1/users/onboarding is the deprecated alias.
                        .requestMatchers(HttpMethod.POST, "/api/v1/users/me/onboarding", "/api/v1/users/onboarding")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("account.self.update", "*")))
                        .requestMatchers("/api/v1/users/me/**")
                        .access((auth, context) -> permissions.require("profile.self", auth, context))
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/users/security-feed", "/api/v1/admin/users/*/activity",
                                "/api/v1/admin/users/*/security-events", "/api/v1/admin/users/*/sessions", "/api/v1/users/*/activity")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("users.activity.read", "*")))
                        .requestMatchers(HttpMethod.GET, "/api/v1/users", "/api/v1/users/**", "/api/v1/admin/users", "/api/v1/admin/users/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("users.read", "users.manage", "*")))
                        .requestMatchers("/api/v1/users", "/api/v1/users/**")
                        .access((auth, context) -> permissions.require("users.manage", auth, context))
                        .requestMatchers("/api/v1/admin/users", "/api/v1/admin/users/**")
                        .access((auth, context) -> permissions.require("users.manage", auth, context))
                        .requestMatchers(HttpMethod.GET, "/api/v1/crm/seo/*/performance", "/api/v1/crm/analytics/**")
                        .access((auth, context) -> permissions.require("crm.analytics.read", auth, context))
                        .requestMatchers(HttpMethod.GET, "/api/v1/crm/**")
                        .access((auth, context) -> permissions.require("crm.school.read", auth, context))
                        .requestMatchers(HttpMethod.POST, "/api/v1/crm/handovers/*/approve")
                        .access((auth, context) -> permissions.require("crm.handover.approve", auth, context))
                        .requestMatchers("/api/v1/crm/**")
                        .access((auth, context) -> permissions.require("crm.deal.manage", auth, context))
                        .requestMatchers(HttpMethod.PUT, "/api/v1/lcms/media/upload/quiz-media/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/lcms/media/blob/quiz-media/**").permitAll()
                        // Dev punch-photo file: the HMAC-signed, 5-minute URL is the authorisation (no session).
                        .requestMatchers(HttpMethod.GET, "/api/v1/timekeeping/photos/file").permitAll()
                        // Public QR scan page of AMS: the unguessable token is the capability, the answer is minimal.
                        .requestMatchers(HttpMethod.GET, "/api/v1/ams/public/qr/*").permitAll()
                        // Holiday look of the ERG Practice desktop app: its sign-in screen asks before login; global, read-only data.
                        .requestMatchers(HttpMethod.GET, "/api/v1/public/app-themes/current").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/curriculum/**", "/api/curriculum/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("curriculum.read", "curriculum.manage", "content.resource.read", "content.manage", "lms.resource.read", "*")))
                        .requestMatchers(HttpMethod.GET, "/api/v1/content/**", "/api/content/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("content.resource.read", "content.manage", "lms.resource.read", "*")))
                        .requestMatchers(HttpMethod.POST, "/api/v1/content/**", "/api/content/items", "/api/content/assets", "/api/content/lectures/google-slides")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.resource.create", "content.manage", "*")))
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/content/**", "/api/content/items/**", "/api/content/assets/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.resource.update", "content.manage", "*")))
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/content/**", "/api/content/items/**", "/api/content/assets/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.resource.delete", "content.manage", "*")))
                        .requestMatchers("/api/v1/curriculum/topics/*/content-items/**", "/api/curriculum/topics/*/content-items/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.resource.share", "content.manage", "curriculum.manage", "*")))
                        .requestMatchers("/api/v1/curriculum/**", "/api/curriculum/**", "/api/v1/content/**", "/api/content/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("content.manage", "curriculum.manage", "*")))
                        .requestMatchers(HttpMethod.PUT, "/api/v1/audit/events/*/legal-hold")
                        .access((auth, context) -> permissions.require("audit.manage", auth, context))
                        .requestMatchers(HttpMethod.GET, "/api/v1/audit/export")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("audit.export", "audit.manage")))
                        .requestMatchers("/api/v1/audit/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("audit.read", "audit.manage")))
                        .requestMatchers("/api/v1/migration/**", "/api/v1/platform/**")
                        .access((auth, context) -> permissions.require("platform.read", auth, context))
                        // Self notification API — requires profile.self only (not notifications.manage)
                        .requestMatchers(HttpMethod.GET, "/api/v1/notifications", "/api/v1/notifications/unread-count")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.notification.read", "profile.self", "*")))
                        .requestMatchers(HttpMethod.GET, "/api/v1/notifications/{id}")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.notification.read", "profile.self", "*")))
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/notifications/{id}/read", "/api/v1/notifications/read-all")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.notification.read", "profile.self", "*")))
                        .requestMatchers(HttpMethod.POST, "/api/v1/notifications/{id}/ack")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.notification.read", "profile.self", "*")))
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/notifications/{id}")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.notification.read", "profile.self", "*")))
                        .requestMatchers(HttpMethod.GET, "/api/v1/notifications/preferences")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.notification.read", "profile.self", "*")))
                        .requestMatchers(HttpMethod.PUT, "/api/v1/notifications/preferences")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("lms.notification.preferences.update", "profile.self", "*")))
                        // Self device API
                        .requestMatchers(HttpMethod.POST, "/api/v1/notification-devices",
                                "/api/v1/notification-devices/unregister", "/api/v1/notification-devices/heartbeat")
                        .access((auth, context) -> permissions.require("profile.self", auth, context))
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/notification-devices/{deviceId}")
                        .access((auth, context) -> permissions.require("profile.self", auth, context))
                        .requestMatchers(HttpMethod.GET, "/api/v1/notification-devices/web-push-config")
                        .access((auth, context) -> permissions.require("profile.self", auth, context))
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/notifications/**", "/api/v1/notifications/**")
                        .access((auth, context) -> permissions.requireAny(auth, context, List.of("notifications.read", "notifications.manage", "*")))
                        // Admin notification API — requires notifications.manage
                        .requestMatchers("/api/v1/admin/notifications/**")
                        .access((auth, context) -> permissions.require("notifications.manage", auth, context))
                        // Fallback catch-all for other notification routes
                        .requestMatchers("/api/v1/notifications/**")
                        .access((auth, context) -> permissions.require("notifications.manage", auth, context))
                        // Shared realtime socket: authenticated here; each topic channel checks its own access.
                        .requestMatchers("/ws").authenticated()
                        .requestMatchers("/api/v1/**").authenticated()
                        .anyRequest().denyAll()
                )
                .addFilterBefore(authenticationFilter, UsernamePasswordAuthenticationFilter.class);
        if (oidcPrincipalBridgeFilter != null) {
            http.addFilterAfter(oidcPrincipalBridgeFilter, OAuth2LoginAuthenticationFilter.class);
        }
        return http.build();
    }

    @Bean
    UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(username);
        };
    }

    @SuppressWarnings("unused")
    private String requestPath(HttpServletRequest request) {
        return request.getRequestURI();
    }
}
