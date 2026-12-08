package com.flowforge.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.notification.service.NotificationService;
import com.flowforge.notification.service.NotificationSseService;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase16RealtimeNotificationIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private NotificationSseService notificationSseService;
    @Autowired private NotificationService notificationService;

    @Test
    void sseStreamRequiresAuthAndDeliversRealtimeNotificationEvents() throws Exception {
        mockMvc.perform(get("/api/v1/notifications/stream"))
            .andExpect(status().isUnauthorized());

        Organization org = new Organization();
        org.setName("Realtime Org " + UUID.randomUUID());
        org.setSlug("rt-" + UUID.randomUUID().toString().substring(0, 8));
        org.setStatus(OrganizationStatus.ACTIVE);
        org = organizationRepository.save(org);

        Role requesterRole = roleRepository.findByName(RoleName.REQUESTER)
            .orElseThrow(() -> new IllegalStateException("REQUESTER role missing"));

        String email = "rt-" + UUID.randomUUID().toString().substring(0, 6) + "@example.com";
        User user = new User();
        user.setOrganization(org);
        user.setFullName("Realtime User");
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        user.setActive(true);
        user.setRoles(new HashSet<>(Set.of(requesterRole)));
        user = userRepository.save(user);

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", TEST_PASSWORD))))
            .andExpect(status().isOk())
            .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
            .path("data").path("accessToken").asText();

        MvcResult mvcResult = mockMvc.perform(get("/api/v1/notifications/stream")
                .header("Authorization", "Bearer " + token)
                .accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(request().asyncStarted())
            .andReturn();

        assertThat(notificationSseService.activeConnectionCount(user.getId())).isGreaterThanOrEqualTo(1);

        FlowForgeNotificationEvent event = FlowForgeNotificationEvent.builder()
            .organizationId(org.getId())
            .recipientUserId(user.getId())
            .type(NotificationType.TASK_ASSIGNED)
            .title("Real-time Task Assigned")
            .message("A new approval task was assigned to you.")
            .actionUrl("/pages/tasks.html")
            .priority(NotificationPriority.HIGH)
            .sendEmail(false)
            .build();
        notificationService.processNotificationEvent(event);

        String body = mvcResult.getResponse().getContentAsString();
        assertThat(body).contains("event:connected");
        assertThat(body).contains("event:notification");
        assertThat(body).contains("Real-time Task Assigned");
    }
}
