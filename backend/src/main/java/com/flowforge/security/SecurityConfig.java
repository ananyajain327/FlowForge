package com.flowforge.security;

import com.flowforge.common.constants.AppConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String API_CSP_POLICY =
        "default-src 'none'; base-uri 'none'; object-src 'none'; frame-ancestors 'none'; form-action 'none'";

    // Swagger UI assets use inline scripts/styles; keep this policy scoped to docs routes only.
    private static final String SWAGGER_CSP_POLICY =
        "default-src 'self'; base-uri 'self'; object-src 'none'; frame-ancestors 'none'; form-action 'self'; "
            + "script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: https:; "
            + "font-src 'self' data:; connect-src 'self'";

    private static final RequestMatcher SWAGGER_MATCHER = new OrRequestMatcher(
        new AntPathRequestMatcher("/swagger-ui.html"),
        new AntPathRequestMatcher("/swagger-ui/**"),
        new AntPathRequestMatcher("/v3/api-docs/**")
    );

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;

    @Value("${flowforge.openapi.enabled:true}")
    private boolean openApiEnabled;

    @Value("${flowforge.security.hsts.enabled:false}")
    private boolean hstsEnabled;

    @Value("${flowforge.security.hsts.include-subdomains:true}")
    private boolean hstsIncludeSubDomains;

    @Value("${flowforge.security.hsts.max-age-seconds:31536000}")
    private long hstsMaxAgeSeconds;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            .headers(headers -> configureHeaders(headers))
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(authenticationEntryPoint)
                .accessDeniedHandler(accessDeniedHandler)
            )
            .authorizeHttpRequests(auth -> {
                auth.requestMatchers(HttpMethod.POST,
                    AppConstants.API_V1_PREFIX + "/auth/bootstrap-admin",
                    AppConstants.API_V1_PREFIX + "/auth/register",
                    AppConstants.API_V1_PREFIX + "/auth/login",
                    AppConstants.API_V1_PREFIX + "/invitations/accept"
                ).permitAll();
                auth.requestMatchers(HttpMethod.GET,
                    AppConstants.API_V1_PREFIX + "/health",
                    AppConstants.API_V1_PREFIX + "/invitations/validate"
                ).permitAll();
                if (openApiEnabled) {
                    auth.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll();
                }
                auth.anyRequest().authenticated();
            })
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private void configureHeaders(HeadersConfigurer<HttpSecurity> headers) {
        headers
            .contentTypeOptions(Customizer.withDefaults())
            .frameOptions(frame -> frame.deny())
            .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
            .permissionsPolicy(perm -> perm.policy("camera=(), microphone=(), geolocation=()"));

        if (hstsEnabled) {
            headers.httpStrictTransportSecurity(hsts -> hsts
                .includeSubDomains(hstsIncludeSubDomains)
                .maxAgeInSeconds(hstsMaxAgeSeconds));
        } else {
            headers.httpStrictTransportSecurity(HeadersConfigurer.HstsConfig::disable);
        }

        if (openApiEnabled) {
            // Strict API CSP by default; relax only for Swagger/OpenAPI docs routes.
            headers.addHeaderWriter(new StaticHeadersWriter("Content-Security-Policy", API_CSP_POLICY) {
                @Override
                public void writeHeaders(jakarta.servlet.http.HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response) {
                    if (!SWAGGER_MATCHER.matches(request)) {
                        super.writeHeaders(request, response);
                    }
                }
            });
            headers.addHeaderWriter(new StaticHeadersWriter("Content-Security-Policy", SWAGGER_CSP_POLICY) {
                @Override
                public void writeHeaders(jakarta.servlet.http.HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response) {
                    if (SWAGGER_MATCHER.matches(request)) {
                        super.writeHeaders(request, response);
                    }
                }
            });
        } else {
            headers.contentSecurityPolicy(csp -> csp.policyDirectives(API_CSP_POLICY));
        }
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
