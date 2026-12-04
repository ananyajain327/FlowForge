package com.flowforge.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.request.dto.CreateRequestDto;
import com.flowforge.request.entity.ServiceRequest;
import com.flowforge.request.repository.ServiceRequestRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RequestIdempotencyIsolationIntegrationTest {

    private static final String TEST_PASSWORD = "Password@1234";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private OrganizationRepository organizationRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ServiceRequestRepository requestRepository;
    @Autowired private WorkflowInstanceRepository workflowInstanceRepository;
    @Autowired private WorkflowTaskRepository workflowTaskRepository;

    private Organization orgA;
    private Organization orgB;
    private Department deptA;
    private Department deptB;
    private User requesterA;
    private User requesterB;
    private User adminA;
    private User adminB;
    private Role roleAdmin;
    private Role roleApprover;
    private Role roleRequester;

    private String requesterAToken;
    private String requesterBToken;
    private String adminAToken;
    private String adminBToken;
    private UUID wfA;
    private UUID wfB;

    @BeforeAll
    void seed() throws Exception {
        roleAdmin = roleRepository.findByName(RoleName.ADMIN).orElseThrow();
        roleApprover = roleRepository.findByName(RoleName.APPROVER).orElseThrow();
        roleRequester = roleRepository.findByName(RoleName.REQUESTER).orElseThrow();

        orgA = createOrg("IdemA-" + UUID.randomUUID().toString().substring(0, 6));
        orgB = createOrg("IdemB-" + UUID.randomUUID().toString().substring(0, 6));
        deptA = createDept(orgA, "DeptA");
        deptB = createDept(orgB, "DeptB");

        adminA = createUser(orgA, deptA, "AdminA", "admina+" + uid() + "@idem.test", Set.of(roleAdmin));
        adminB = createUser(orgB, deptB, "AdminB", "adminb+" + uid() + "@idem.test", Set.of(roleAdmin));
        requesterA = createUser(orgA, deptA, "ReqA", "reqa+" + uid() + "@idem.test", Set.of(roleRequester));
        requesterB = createUser(orgB, deptB, "ReqB", "reqb+" + uid() + "@idem.test", Set.of(roleRequester));
        createUser(orgA, deptA, "ApproverA", "appa+" + uid() + "@idem.test", Set.of(roleApprover));
        createUser(orgB, deptB, "ApproverB", "appb+" + uid() + "@idem.test", Set.of(roleApprover));

        requesterAToken = login(requesterA.getEmail());
        requesterBToken = login(requesterB.getEmail());
        adminAToken = login(adminA.getEmail());
        adminBToken = login(adminB.getEmail());

        wfA = createAndPublishWorkflow(adminAToken, "Idem-WF-A-" + uid());
        wfB = createAndPublishWorkflow(adminBToken, "Idem-WF-B-" + uid());
    }

    @Test
    void sameOrgSameKey_conflictsAndDoesNotCreateDuplicate() throws Exception {
        String key = "same-org-" + uid();
        CreateRequestDto dto = new CreateRequestDto(wfA, deptA.getId(), "A1", "d", Map.of("reason", "x"), false, key);

        MvcResult first = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID firstId = UUID.fromString(objectMapper.readTree(first.getResponse().getContentAsString()).path("data").path("id").asText());

        mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("CONFLICT"));

        List<ServiceRequest> matches = requestRepository.searchRequests(orgA.getId(), null, null, null, null, null, null, "A1",
            org.springframework.data.domain.PageRequest.of(0, 20)).getContent()
            .stream().filter(r -> key.equals(r.getIdempotencyKey())).toList();
        assertThat(matches).hasSize(1);
        ServiceRequest stored = matches.get(0);
        assertThat(stored.getId()).isEqualTo(firstId);
        assertThat(requestRepository.findByOrganizationIdAndIdempotencyKey(orgA.getId(), key)).isPresent();

        assertThat(workflowInstanceRepository.existsByOrganizationIdAndIdempotencyKey(orgA.getId(), key)).isTrue();
        assertThat(requestRepository.findByOrganizationIdAndIdempotencyKey(orgA.getId(), key).orElseThrow().getWorkflowInstance().getId())
            .isEqualTo(stored.getWorkflowInstance().getId());
        assertThat(workflowTaskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(stored.getId(), orgA.getId())).hasSize(1);
    }

    @Test
    void differentOrgsSameKey_areIndependent() throws Exception {
        String sharedKey = "shared-key-" + uid();
        CreateRequestDto dtoA = new CreateRequestDto(wfA, deptA.getId(), "SharedA", "d", Map.of("reason", "a"), false, sharedKey);
        CreateRequestDto dtoB = new CreateRequestDto(wfB, deptB.getId(), "SharedB", "d", Map.of("reason", "b"), false, sharedKey);

        MvcResult resA = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterAToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dtoA)))
            .andExpect(status().isCreated())
            .andReturn();
        MvcResult resB = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + requesterBToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dtoB)))
            .andExpect(status().isCreated())
            .andReturn();

        UUID idA = UUID.fromString(objectMapper.readTree(resA.getResponse().getContentAsString()).path("data").path("id").asText());
        UUID idB = UUID.fromString(objectMapper.readTree(resB.getResponse().getContentAsString()).path("data").path("id").asText());
        assertThat(idA).isNotEqualTo(idB);

        ServiceRequest a = requestRepository.findByOrganizationIdAndIdempotencyKey(orgA.getId(), sharedKey).orElseThrow();
        ServiceRequest b = requestRepository.findByOrganizationIdAndIdempotencyKey(orgB.getId(), sharedKey).orElseThrow();
        assertThat(a.getOrganizationId()).isEqualTo(orgA.getId());
        assertThat(b.getOrganizationId()).isEqualTo(orgB.getId());
        assertThat(a.getId()).isNotEqualTo(b.getId());
        assertThat(a.getWorkflowInstance().getId()).isNotEqualTo(b.getWorkflowInstance().getId());

        assertThat(workflowInstanceRepository.existsByOrganizationIdAndIdempotencyKey(orgA.getId(), sharedKey));
        assertThat(workflowInstanceRepository.existsByOrganizationIdAndIdempotencyKey(orgB.getId(), sharedKey));
        assertThat(workflowTaskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(idA, orgA.getId())).hasSize(1);
        assertThat(workflowTaskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(idB, orgB.getId())).hasSize(1);
        assertThat(workflowTaskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(idA, orgB.getId())).isEmpty();
        assertThat(workflowTaskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(idB, orgA.getId())).isEmpty();

        // Org A cannot access Org B request by id (no cross-tenant leak/replay surface)
        mockMvc.perform(get("/api/v1/requests/" + idB)
                .header("Authorization", "Bearer " + requesterAToken))
            .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/requests/" + idA)
                .header("Authorization", "Bearer " + requesterBToken))
            .andExpect(status().isNotFound());
    }

    @Test
    void concurrentSameOrgSameKey_onlyOneRequestCreated() throws Exception {
        String key = "concurrent-" + uid();
        CreateRequestDto dto = new CreateRequestDto(wfA, deptA.getId(), "Concurrent", "d", Map.of("reason", "x"), false, key);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger created = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();
        AtomicReference<Throwable> workerError = new AtomicReference<>();

        Future<?> f1 = pool.submit(() -> runCreateAttempt(ready, start, requesterAToken, dto, created, conflict, workerError));
        Future<?> f2 = pool.submit(() -> runCreateAttempt(ready, start, requesterAToken, dto, created, conflict, workerError));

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
        List<ServiceRequest> matches = requestRepository.searchRequests(orgA.getId(), null, null, null, null, null, null, "Concurrent",
            org.springframework.data.domain.PageRequest.of(0, 50)).getContent()
            .stream().filter(r -> key.equals(r.getIdempotencyKey())).toList();
        assertThat(matches).hasSize(1);
        ServiceRequest stored = matches.get(0);
        assertThat(workflowInstanceRepository.existsByOrganizationIdAndIdempotencyKey(orgA.getId(), key)).isTrue();
        assertThat(requestRepository.findByOrganizationIdAndIdempotencyKey(orgA.getId(), key).orElseThrow().getWorkflowInstance().getId())
            .isEqualTo(stored.getWorkflowInstance().getId());
        assertThat(workflowTaskRepository.findByRequestIdAndOrganizationIdOrderByCreatedAtAsc(stored.getId(), orgA.getId())).hasSize(1);
        // side-effect guard: no extra request rows for same org+key
        long requestCountForKey = requestRepository.searchRequests(orgA.getId(), null, null, null, null, null, null, null,
            org.springframework.data.domain.PageRequest.of(0, 200)).getContent()
            .stream().filter(r -> key.equals(r.getIdempotencyKey())).count();
        assertThat(requestCountForKey).isEqualTo(1);
    }

    private void runCreateAttempt(CountDownLatch ready, CountDownLatch start, String token, CreateRequestDto dto,
                                  AtomicInteger created, AtomicInteger conflict, AtomicReference<Throwable> workerError) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                workerError.compareAndSet(null, new AssertionError("Start latch timed out"));
                return;
            }
            int code = postCreate(token, dto);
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

    private int postCreate(String token, CreateRequestDto dto) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/requests")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
            .andReturn();
        return res.getResponse().getStatus();
    }

    private String uid() { return UUID.randomUUID().toString().substring(0, 8); }

    private Organization createOrg(String name) {
        Organization org = new Organization();
        org.setName(name);
        org.setSlug(name.toLowerCase());
        org.setStatus(OrganizationStatus.ACTIVE);
        return organizationRepository.saveAndFlush(org);
    }

    private Department createDept(Organization org, String name) {
        Department d = new Department();
        d.setOrganization(org);
        d.setName(name);
        d.setCode(name.toLowerCase());
        d.setStatus(DepartmentStatus.ACTIVE);
        return departmentRepository.saveAndFlush(d);
    }

    private User createUser(Organization org, Department dept, String fullName, String email, Set<Role> roles) {
        User u = new User();
        u.setOrganization(org);
        u.setDepartment(dept);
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

    private UUID createAndPublishWorkflow(String adminToken, String name) throws Exception {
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
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wfId = UUID.fromString(objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").path("id").asText());
        mockMvc.perform(post("/api/v1/workflows/" + wfId + "/publish")
                .header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk());
        return wfId;
    }
}