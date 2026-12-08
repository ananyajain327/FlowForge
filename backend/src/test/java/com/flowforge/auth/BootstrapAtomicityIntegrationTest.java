package com.flowforge.auth;

import com.flowforge.auth.dto.RegisterRequest;
import com.flowforge.common.exception.ForbiddenActionException;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.user.RoleName;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
@ActiveProfiles("test")
class BootstrapAtomicityIntegrationTest {

    @Autowired private AuthenticationService authenticationService;
    @Autowired private UserRepository userRepository;
    @Autowired private OrganizationRepository organizationRepository;

    @AfterEach
    void reset() {
        Object target = AopTestUtils.getTargetObject(authenticationService);
        ReflectionTestUtils.setField(target, "bootstrapEnabled", false);
        ReflectionTestUtils.setField(target, "bootstrapSecret", "");
    }

    @Test
    void concurrentBootstrapAllowsOnlyOneInitialAdmin() throws Exception {
        removeAllAdmins();
        Object target = AopTestUtils.getTargetObject(authenticationService);
        ReflectionTestUtils.setField(target, "bootstrapEnabled", true);
        ReflectionTestUtils.setField(target, "bootstrapSecret", "top-secret");

        long adminsBefore = userRepository.countByRoles_Name(RoleName.ADMIN);
        long usersBefore = userRepository.count();
        long orgsBefore = organizationRepository.count();
        String email1 = "race1-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String email2 = "race2-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> err1 = new AtomicReference<>();
        AtomicReference<Throwable> err2 = new AtomicReference<>();
        AtomicReference<Object> ok = new AtomicReference<>();

        Future<?> f1 = pool.submit(() -> runBootstrap(ready, start, err1, ok, email1));
        Future<?> f2 = pool.submit(() -> runBootstrap(ready, start, err2, ok, email2));
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        f1.get(20, TimeUnit.SECONDS);
        f2.get(20, TimeUnit.SECONDS);
        pool.shutdown();
        assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();

        int forbidden = 0;
        for (AtomicReference<Throwable> ref : new AtomicReference[]{err1, err2}) {
            Throwable t = ref.get();
            if (t != null) {
                assertThat(t).isInstanceOf(ForbiddenActionException.class);
                forbidden++;
            }
        }
        assertThat(ok.get()).isNotNull();
        assertThat(forbidden).isEqualTo(1);
        assertThat(userRepository.countByRoles_Name(RoleName.ADMIN)).isEqualTo(adminsBefore + 1);
        assertThat(userRepository.count()).isEqualTo(usersBefore + 1);
        assertThat(organizationRepository.count()).isEqualTo(orgsBefore + 1);
        assertThat(userRepository.findByEmailIgnoreCase(email1).isPresent()
            ^ userRepository.findByEmailIgnoreCase(email2).isPresent()).isTrue();

        // Repeat bootstrap is rejected after the single successful initialization.
        assertThatThrownBy(() -> authenticationService.bootstrapFirstAdmin(
            new RegisterRequest("Late", "late-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com", "StrongPass123", "StrongPass123", "Late Org"),
            "top-secret"
        )).isInstanceOf(ForbiddenActionException.class);
    }

    @Test
    void bootstrapFailureRollsBackWithoutPartialData() {
        removeAllAdmins();
        Object target = AopTestUtils.getTargetObject(authenticationService);
        ReflectionTestUtils.setField(target, "bootstrapEnabled", true);
        ReflectionTestUtils.setField(target, "bootstrapSecret", "top-secret");

        ApplicationEventPublisher original = (ApplicationEventPublisher) ReflectionTestUtils.getField(target, "eventPublisher");
        ApplicationEventPublisher failing = org.mockito.Mockito.mock(ApplicationEventPublisher.class);
        doThrow(new RuntimeException("boom")).when(failing).publishEvent(any(Object.class));
        ReflectionTestUtils.setField(target, "eventPublisher", failing);

        long adminsBefore = userRepository.countByRoles_Name(RoleName.ADMIN);
        long usersBefore = userRepository.count();
        long orgsBefore = organizationRepository.count();
        String email = "rollback-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";

        try {
            assertThatThrownBy(() -> authenticationService.bootstrapFirstAdmin(
                new RegisterRequest("Rollback", email, "StrongPass123", "StrongPass123", "Rollback Org"),
                "top-secret"
            )).isInstanceOf(RuntimeException.class).hasMessageContaining("boom");
        } finally {
            ReflectionTestUtils.setField(target, "eventPublisher", original);
        }

        assertThat(userRepository.countByRoles_Name(RoleName.ADMIN)).isEqualTo(adminsBefore);
        assertThat(userRepository.count()).isEqualTo(usersBefore);
        assertThat(organizationRepository.count()).isEqualTo(orgsBefore);
        assertThat(userRepository.findByEmailIgnoreCase(email)).isEmpty();
        assertThat(organizationRepository.findAll().stream().noneMatch(o -> "Rollback Org".equals(o.getName()))).isTrue();
    }

    private void removeAllAdmins() {
        userRepository.findAll().forEach(u -> {
            User loaded = userRepository.findByIdWithDetails(u.getId()).orElseThrow();
            if (loaded.getRoles().removeIf(r -> r.getName() == RoleName.ADMIN)) {
                userRepository.saveAndFlush(loaded);
            }
        });
    }

    private void runBootstrap(CountDownLatch ready, CountDownLatch start, AtomicReference<Throwable> err, AtomicReference<Object> ok, String email) {
        try {
            ready.countDown();
            assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
            Object res = authenticationService.bootstrapFirstAdmin(
                new RegisterRequest("Admin", email, "StrongPass123", "StrongPass123", "Org " + email),
                "top-secret"
            );
            ok.set(res);
        } catch (Throwable t) {
            err.set(t);
        }
    }
}