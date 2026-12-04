package com.flowforge.workflowengine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.task.repository.WorkflowTaskRepository;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import com.flowforge.workflow.ApprovalPolicy;
import com.flowforge.workflow.AssigneeType;
import com.flowforge.workflow.FormFieldType;
import com.flowforge.workflow.StepType;
import com.flowforge.workflow.TransitionRouteType;
import com.flowforge.workflow.dto.FormDefinitionDto;
import com.flowforge.workflow.dto.FormFieldDto;
import com.flowforge.workflow.dto.SlaConfigDto;
import com.flowforge.workflow.dto.WorkflowRequest;
import com.flowforge.workflow.dto.WorkflowStepDto;
import com.flowforge.workflow.dto.WorkflowTransitionDto;
import com.flowforge.workflowengine.dto.StartWorkflowRequest;
import com.flowforge.workflowengine.entity.WorkflowInstance;
import com.flowforge.workflowengine.repository.WorkflowExecutionEventRepository;
import com.flowforge.workflowengine.repository.WorkflowInstanceRepository;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WorkflowIdempotencyConcurrencyIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private WorkflowInstanceRepository workflowInstanceRepository;
    @Autowired private WorkflowTaskRepository workflowTaskRepository;
    @Autowired private WorkflowExecutionEventRepository workflowExecutionEventRepository;

    private Organization org;
    private User admin;
    private String adminToken;
    private UUID workflowId;

    @BeforeAll
    void seed() throws Exception {
        Role roleAdmin = roleRepository.findByName(RoleName.ADMIN).orElseThrow();
        Role roleApprover = roleRepository.findByName(RoleName.APPROVER).orElseThrow();
        org = new Organization();
        org.setName("WFIDEM-" + UUID.randomUUID().toString().substring(0, 6));
        org.setSlug("wfidem-" + UUID.randomUUID().toString().substring(0, 6));
        org.setStatus(OrganizationStatus.ACTIVE);
        org = organizationRepository.saveAndFlush(org);

        admin = createUser(org, "Admin", "wfidem-admin+" + uid() + "@idem.test", Set.of(roleAdmin));
        createUser(org, "Approver", "wfidem-approver+" + uid() + "@idem.test", Set.of(roleApprover));
        adminToken = login(admin.getEmail());
        workflowId = createAndPublishWorkflow(adminToken, "WF-IDEM-" + uid());
    }

    @Test
    void concurrentStart_sameOrgSameKey_onlyOneInstanceCreated() throws Exception {
        String key = "wf-concurrent-" + uid();
        StartWorkflowRequest req = new StartWorkflowRequest(workflowId, Map.of("reason", "x"), key);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger created = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();
        AtomicReference<Throwable> workerError = new AtomicReference<>();

        Future<?> f1 = pool.submit(() -> runStartAttempt(ready, start, req, created, conflict, workerError));
        Future<?> f2 = pool.submit(() -> runStartAttempt(ready, start, req, created, conflict, workerError));

        assertThat(ready.await(5, TimeUnit.SECONDS)).as("workers ready").isTrue();
        start.countDown();
        f1.get(20, TimeUnit.SECONDS);
        f2.get(20, TimeUnit.SECONDS);
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).as("executor terminated").isTrue();
        if (workerError.get() != null) {
            throw new AssertionError("Worker failed unexpectedly", workerError.get());
        }

        assertThat(created.get()).isEqualTo(1);
        assertThat(conflict.get()).isEqualTo(1);
        assertThat(workflowInstanceRepository.existsByOrganizationIdAndIdempotencyKey(org.getId(), key)).isTrue();

        List<WorkflowInstance> matches = workflowInstanceRepository.findAll().stream()
            .filter(i -> key.equals(i.getIdempotencyKey()) && org.getId().equals(i.getOrganizationId()))
            .toList();
        assertThat(matches).hasSize(1);

        UUID instanceId = matches.get(0).getId();
        assertThat(workflowTaskRepository.findByWorkflowInstanceIdAndStatusIn(instanceId, java.util.EnumSet.allOf(com.flowforge.task.TaskStatus.class))).hasSize(1);
        assertThat(workflowExecutionEventRepository.findByInstanceIdOrderByOccurredAtAsc(instanceId)).isNotEmpty();
        long startedEvents = workflowExecutionEventRepository.findByInstanceIdOrderByOccurredAtAsc(instanceId).stream()
            .filter(e -> e.getEventType() == ExecutionEventType.WORKFLOW_STARTED)
            .count();
        assertThat(startedEvents).isEqualTo(1);
    }

    private void runStartAttempt(CountDownLatch ready, CountDownLatch startLatch, StartWorkflowRequest req,
                                 AtomicInteger created, AtomicInteger conflict, AtomicReference<Throwable> workerError) {
        ready.countDown();
        try {
            if (!startLatch.await(5, TimeUnit.SECONDS)) {
                workerError.compareAndSet(null, new AssertionError("Start latch timed out"));
                return;
            }
            int code = postStart(req);
            if (code == 201) {
                created.incrementAndGet();
            } else if (code == 409) {
                conflict.incrementAndGet();
            } else {
                workerError.compareAndSet(null, new AssertionError("Unexpected HTTP status: " + code));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            workerError.compareAndSet(null, e);
        } catch (Exception e) {
            workerError.compareAndSet(null, e);
        }
    }

    private int postStart(StartWorkflowRequest req) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/workflow-instances")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andReturn();
        return res.getResponse().getStatus();
    }

    private String uid() { return UUID.randomUUID().toString().substring(0, 8); }

    private User createUser(Organization organization, String fullName, String email, Set<Role> roles) {
        User u = new User();
        u.setOrganization(organization);
        u.setFullName(fullName);
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(TEST_PASSWORD));
        u.setRoles(roles);
        u.setActive(true);
        return userRepository.saveAndFlush(u);
    }

    private String login(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + TEST_PASSWORD + "\"}"))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode body = objectMapper.readTree(res.getResponse().getContentAsString());
        return body.path("data").path("accessToken").asText();
    }

    private UUID createAndPublishWorkflow(String token, String name) throws Exception {
        WorkflowRequest req = new WorkflowRequest(
            name, null, "desc", "GENERAL", new SlaConfigDto(24, 4, true),
            new FormDefinitionDto(null, "F", "d", List.of(
                new FormFieldDto(null, "reason", "Reason", FormFieldType.TEXT, null, null, null, true, List.of(), null, 1)
            )),
            List.of(
                new WorkflowStepDto(null, "start", "Start", null, StepType.START, 1, null, null, null, null, null, null, true, true, null, 0, 0),
                new WorkflowStepDto(null, "approval", "Approval", null, StepType.APPROVAL, 2, AssigneeType.ROLE, RoleName.APPROVER, null, null, ApprovalPolicy.ANY_ONE, 24, true, true, null, 0, 0),
                new WorkflowStepDto(null, "end", "End", null, StepType.END, 3, null, null, null, null, null, null, true, true, null, 0, 0)
            ),
            List.of(
                new WorkflowTransitionDto(null, "start", "approval", null, TransitionRouteType.DEFAULT, null, 1),
                new WorkflowTransitionDto(null, "approval", "end", null, TransitionRouteType.NEXT, null, 1)
            )
        );
        MvcResult createRes = mockMvc.perform(post("/api/v1/workflows")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").path("id").asText());
        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk());
        return wfId;
    }
}