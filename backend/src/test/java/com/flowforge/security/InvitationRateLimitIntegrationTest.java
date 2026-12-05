package com.flowforge.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "flowforge.mail.scheduler-enabled=false",
    "flowforge.security.trusted-proxies=127.0.0.1,::1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InvitationRateLimitIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthRateLimiter authRateLimiter;

    @BeforeEach
    void setup() {
        authRateLimiter.clearAll();
        authRateLimiter.setMaxAttemptsPerMinute(2);
    }

    @Test
    void validateInvitationIsRateLimitedByIpOnlyAndDoesNotUseTokenAsKey() throws Exception {
        // First two requests consume the IP bucket (invalid token => app 4xx, but NOT 429).
        mockMvc.perform(get("/api/v1/invitations/validate").param("token", "token-a")
                .with(req -> { req.setRemoteAddr("198.51.100.44"); return req; }))
            .andExpect(result -> {
                int st = result.getResponse().getStatus();
                if (st == 429) throw new AssertionError("unexpected 429 on first call");
            });
        mockMvc.perform(get("/api/v1/invitations/validate").param("token", "token-b")
                .with(req -> { req.setRemoteAddr("198.51.100.44"); return req; }))
            .andExpect(result -> {
                int st = result.getResponse().getStatus();
                if (st == 429) throw new AssertionError("unexpected 429 on second call");
            });

        // Different token, same real IP => 429 proves raw token is not the limiter key.
        mockMvc.perform(get("/api/v1/invitations/validate").param("token", "token-c")
                .with(req -> { req.setRemoteAddr("198.51.100.44"); return req; }))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"))
            .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"));
    }

    @Test
    void acceptInvitationIsRateLimitedByIpOnlyAndIgnoresSpoofedForwardedFor() throws Exception {
        // Valid-shaped payloads so request passes bean validation and reaches controller rate-limit check.
        String bodyA = "{\"token\":\"token-a\",\"fullName\":\"A User\",\"password\":\"Password@123\",\"confirmPassword\":\"Password@123\"}";
        String bodyB = "{\"token\":\"token-b\",\"fullName\":\"B User\",\"password\":\"Password@123\",\"confirmPassword\":\"Password@123\"}";
        String bodyC = "{\"token\":\"token-c\",\"fullName\":\"C User\",\"password\":\"Password@123\",\"confirmPassword\":\"Password@123\"}";

        // Remote peer is not a trusted proxy, so XFF is ignored and real remote IP is used.
        mockMvc.perform(post("/api/v1/invitations/accept")
                .contentType("application/json")
                .header("X-Forwarded-For", "203.0.113.1")
                .with(req -> { req.setRemoteAddr("198.51.100.77"); return req; })
                .content(bodyA))
            .andExpect(result -> {
                int st = result.getResponse().getStatus();
                if (st == 429) throw new AssertionError("unexpected 429 on first call");
            });
        mockMvc.perform(post("/api/v1/invitations/accept")
                .contentType("application/json")
                .header("X-Forwarded-For", "203.0.113.2")
                .with(req -> { req.setRemoteAddr("198.51.100.77"); return req; })
                .content(bodyB))
            .andExpect(result -> {
                int st = result.getResponse().getStatus();
                if (st == 429) throw new AssertionError("unexpected 429 on second call");
            });

        // Different token + different spoofed XFF, same real remote IP => 429.
        mockMvc.perform(post("/api/v1/invitations/accept")
                .contentType("application/json")
                .header("X-Forwarded-For", "203.0.113.3")
                .with(req -> { req.setRemoteAddr("198.51.100.77"); return req; })
                .content(bodyC))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().string("Retry-After", not(blankOrNullString())))
            .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"));
    }
}
