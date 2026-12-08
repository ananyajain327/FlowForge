package com.flowforge.auth;

import com.flowforge.auth.dto.RegisterRequest;
import com.flowforge.common.exception.ForbiddenActionException;
import com.flowforge.user.RoleName;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BootstrapAdminSeederIntegrationTest {

    @Autowired
    private BootstrapAdminSeeder bootstrapAdminSeeder;

    @Autowired
    private AuthenticationService authenticationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void isolateAdminState() {
        userRepository.findAll().forEach(u -> {
            if (u.getRoles().removeIf(r -> r.getName() == RoleName.ADMIN)) {
                userRepository.saveAndFlush(u);
            }
        });
        // Controlled bootstrap tests explicitly configure the seeder/service inputs on the real target (service may be proxied).
        Object target = AopTestUtils.getTargetObject(authenticationService);
        ReflectionTestUtils.setField(target, "bootstrapEnabled", true);
        ReflectionTestUtils.setField(target, "bootstrapSecret", "test-bootstrap-secret");
    }

    private void setBootstrapConfig(boolean enabled, String secret) {
        Object target = AopTestUtils.getTargetObject(authenticationService);
        ReflectionTestUtils.setField(target, "bootstrapEnabled", enabled);
        ReflectionTestUtils.setField(target, "bootstrapSecret", secret);
    }

    @Test
    void createsFirstAdminWhenNoneExistsAndCredentialsProvided() throws Exception {
        long adminsBefore = userRepository.countByRoles_Name(RoleName.ADMIN);

        BootstrapAdminSeeder seeder = newSeeder("admin-bootstrap@example.com", "StrongPass123!", "FlowForge Admin", "FlowForge Workspace", "test-bootstrap-secret");
        seeder.run(new DefaultApplicationArguments(new String[0]));

        assertThat(userRepository.countByRoles_Name(RoleName.ADMIN)).isEqualTo(adminsBefore + 1);
        User admin = userRepository.findByEmailWithDetails("admin-bootstrap@example.com").orElseThrow();
        assertThat(admin.getRoles()).extracting(r -> r.getName().name()).containsExactly("ADMIN");
        assertThat(admin.isActive()).isTrue();
        assertThat(admin.getOrganization()).isNotNull();
        assertThat(admin.getOrganization().getName()).isEqualTo("FlowForge Workspace");
    }

    @Test
    void passwordIsStoredAsHashNotPlaintext() throws Exception {
        BootstrapAdminSeeder seeder = newSeeder("hash-check@example.com", "StrongPass123!", "Admin", "Hash Org", "test-bootstrap-secret");
        seeder.run(new DefaultApplicationArguments(new String[0]));

        User admin = userRepository.findByEmailWithDetails("hash-check@example.com").orElseThrow();
        assertThat(admin.getPasswordHash()).isNotEqualTo("StrongPass123!");
        assertThat(admin.getPasswordHash()).startsWith("$2");
        assertThat(passwordEncoder.matches("StrongPass123!", admin.getPasswordHash())).isTrue();
    }

    @Test
    void rerunDoesNotCreateDuplicateAdmin() throws Exception {
        BootstrapAdminSeeder seeder = newSeeder("nodup@example.com", "StrongPass123!", "Admin", "NoDup Org", "test-bootstrap-secret");
        seeder.run(new DefaultApplicationArguments(new String[0]));
        long afterFirst = userRepository.countByRoles_Name(RoleName.ADMIN);

        seeder.run(new DefaultApplicationArguments(new String[0]));
        assertThat(userRepository.countByRoles_Name(RoleName.ADMIN)).isEqualTo(afterFirst);
    }

    @Test
    void doesNotOverwriteExistingAdmin() throws Exception {
        RegisterRequest existing = new RegisterRequest("Existing Admin", "existing-admin@example.com",
            "StrongPass123!", "StrongPass123!", "Existing Org");
        authenticationService.bootstrapFirstAdmin(existing, "test-bootstrap-secret");
        User before = userRepository.findByEmailWithDetails("existing-admin@example.com").orElseThrow();
        String hashBefore = before.getPasswordHash();

        BootstrapAdminSeeder seeder = newSeeder("new-admin@example.com", "DifferentPass123!", "New Admin", "New Org", "test-bootstrap-secret");
        seeder.run(new DefaultApplicationArguments(new String[0]));

        User after = userRepository.findByEmailWithDetails("existing-admin@example.com").orElseThrow();
        assertThat(after.getPasswordHash()).isEqualTo(hashBefore);
        assertThat(userRepository.findByEmailIgnoreCase("new-admin@example.com")).isEmpty();
    }

    @Test
    void missingCredentialsDoNotCreateAdmin() throws Exception {
        long before = userRepository.countByRoles_Name(RoleName.ADMIN);

        newSeeder("", "StrongPass123!", "Admin", "Org", "test-bootstrap-secret").run(new DefaultApplicationArguments(new String[0]));
        newSeeder("admin@example.com", "", "Admin", "Org", "test-bootstrap-secret").run(new DefaultApplicationArguments(new String[0]));
        newSeeder("   ", "   ", "Admin", "Org", "test-bootstrap-secret").run(new DefaultApplicationArguments(new String[0]));

        assertThat(userRepository.countByRoles_Name(RoleName.ADMIN)).isEqualTo(before);
    }

    @Test
    void invalidConfigIsHandledSafely_passwordMismatchThrowsNoPartialUser() throws Exception {
        long adminsBefore = userRepository.countByRoles_Name(RoleName.ADMIN);
        long usersBefore = userRepository.count();

        assertThatThrownBy(() -> authenticationService.bootstrapFirstAdmin(
            new RegisterRequest("Bad Admin", "bad-admin@example.com", "StrongPass123!", "Mismatch123!", "Org"),
            "test-bootstrap-secret"
        )).isInstanceOf(Exception.class);

        assertThat(userRepository.countByRoles_Name(RoleName.ADMIN)).isEqualTo(adminsBefore);
        assertThat(userRepository.count()).isEqualTo(usersBefore);
        assertThat(userRepository.findByEmailIgnoreCase("bad-admin@example.com")).isEmpty();
    }

    @Test
    void normalRegistrationCreatesWorkspaceAdminOwner() throws Exception {
        setBootstrapConfig(false, "test-bootstrap-secret");
        var res = authenticationService.register(new RegisterRequest(
            "Normal User", "normal-reg@example.com", "StrongPass123!", "StrongPass123!", "Normal Org"
        ));
        assertThat(res.user().roles()).containsExactly("ADMIN");
        User saved = userRepository.findByEmailWithDetails("normal-reg@example.com").orElseThrow();
        assertThat(saved.getRoles()).extracting(r -> r.getName().name()).containsExactly("ADMIN");
        assertThat(saved.getOrganization().getName()).isEqualTo("Normal Org");
    }

    @Test
    void bootstrapDisabledByDefaultFailsClosed() {
        setBootstrapConfig(false, "test-bootstrap-secret");
        assertThatThrownBy(() -> authenticationService.bootstrapFirstAdmin(
            new RegisterRequest("Admin", "disabled@example.com", "StrongPass123!", "StrongPass123!", "Org"),
            "test-bootstrap-secret"
        )).isInstanceOf(ForbiddenActionException.class);
        assertThat(userRepository.findByEmailIgnoreCase("disabled@example.com")).isEmpty();
    }

    private BootstrapAdminSeeder newSeeder(String email, String password, String name, String orgName, String secret) throws Exception {
        BootstrapAdminSeeder seeder = new BootstrapAdminSeeder(userRepository, authenticationService);
        setField(seeder, "bootstrapEnabled", true);
        setField(seeder, "adminEmail", email);
        setField(seeder, "adminPassword", password);
        setField(seeder, "adminName", name);
        setField(seeder, "organizationName", orgName);
        setField(seeder, "bootstrapSecret", secret);
        return seeder;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                var f = type.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}