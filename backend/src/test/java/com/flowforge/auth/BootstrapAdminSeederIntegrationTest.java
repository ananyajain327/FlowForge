package com.flowforge.auth;

import com.flowforge.auth.dto.RegisterRequest;
import com.flowforge.user.RoleName;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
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

    @org.junit.jupiter.api.BeforeEach
    void isolateAdminState() {
        // Ensure deterministic baseline regardless of committed data from other test classes.
        // Runs inside this test's transaction so changes roll back and do not affect other tests.
        userRepository.findAll().forEach(u -> {
            if (u.getRoles().removeIf(r -> r.getName() == RoleName.ADMIN)) {
                userRepository.saveAndFlush(u);
            }
        });
    }

    @Test
    void createsFirstAdminWhenNoneExistsAndCredentialsProvided() throws Exception {
        long adminsBefore = userRepository.countByRoles_Name(RoleName.ADMIN);

        BootstrapAdminSeeder seeder = newSeeder("admin-bootstrap@example.com", "StrongPass123!", "FlowForge Admin", "FlowForge Workspace", "");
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
        BootstrapAdminSeeder seeder = newSeeder("hash-check@example.com", "StrongPass123!", "Admin", "Hash Org", "");
        seeder.run(new DefaultApplicationArguments(new String[0]));

        User admin = userRepository.findByEmailWithDetails("hash-check@example.com").orElseThrow();
        assertThat(admin.getPasswordHash()).isNotEqualTo("StrongPass123!");
        assertThat(admin.getPasswordHash()).startsWith("$2");
        assertThat(passwordEncoder.matches("StrongPass123!", admin.getPasswordHash())).isTrue();
    }

    @Test
    void rerunDoesNotCreateDuplicateAdmin() throws Exception {
        BootstrapAdminSeeder seeder = newSeeder("nodup@example.com", "StrongPass123!", "Admin", "NoDup Org", "");
        seeder.run(new DefaultApplicationArguments(new String[0]));
        long afterFirst = userRepository.countByRoles_Name(RoleName.ADMIN);

        // simulate restart: run again
        seeder.run(new DefaultApplicationArguments(new String[0]));
        assertThat(userRepository.countByRoles_Name(RoleName.ADMIN)).isEqualTo(afterFirst);
    }

    @Test
    void doesNotOverwriteExistingAdmin() throws Exception {
        // create an existing admin first
        RegisterRequest existing = new RegisterRequest("Existing Admin", "existing-admin@example.com",
            "StrongPass123!", "StrongPass123!", "Existing Org");
        authenticationService.bootstrapFirstAdmin(existing, "");
        User before = userRepository.findByEmailWithDetails("existing-admin@example.com").orElseThrow();
        String hashBefore = before.getPasswordHash();

        BootstrapAdminSeeder seeder = newSeeder("new-admin@example.com", "DifferentPass123!", "New Admin", "New Org", "");
        seeder.run(new DefaultApplicationArguments(new String[0]));

        User after = userRepository.findByEmailWithDetails("existing-admin@example.com").orElseThrow();
        assertThat(after.getPasswordHash()).isEqualTo(hashBefore);
        assertThat(userRepository.findByEmailIgnoreCase("new-admin@example.com")).isEmpty();
    }

    @Test
    void missingCredentialsDoNotCreateAdmin() throws Exception {
        long before = userRepository.countByRoles_Name(RoleName.ADMIN);

        newSeeder("", "StrongPass123!", "Admin", "Org", "").run(new DefaultApplicationArguments(new String[0]));
        newSeeder("admin@example.com", "", "Admin", "Org", "").run(new DefaultApplicationArguments(new String[0]));
        newSeeder("   ", "   ", "Admin", "Org", "").run(new DefaultApplicationArguments(new String[0]));

        assertThat(userRepository.countByRoles_Name(RoleName.ADMIN)).isEqualTo(before);
    }

    @Test
    void invalidConfigIsHandledSafely_passwordMismatchThrowsNoPartialUser() throws Exception {
        long adminsBefore = userRepository.countByRoles_Name(RoleName.ADMIN);
        long usersBefore = userRepository.count();

        assertThatThrownBy(() -> authenticationService.bootstrapFirstAdmin(
            new RegisterRequest("Bad Admin", "bad-admin@example.com", "StrongPass123!", "Mismatch123!", "Org"),
            ""
        )).isInstanceOf(Exception.class);

        assertThat(userRepository.countByRoles_Name(RoleName.ADMIN)).isEqualTo(adminsBefore);
        assertThat(userRepository.count()).isEqualTo(usersBefore);
        assertThat(userRepository.findByEmailIgnoreCase("bad-admin@example.com")).isEmpty();
    }

    @Test
    void normalRegistrationStillCreatesOnlyRequester() throws Exception {
        var res = authenticationService.register(new RegisterRequest(
            "Normal User", "normal-reg@example.com", "StrongPass123!", "StrongPass123!", "Normal Org"
        ));
        assertThat(res.user().roles()).containsExactly("REQUESTER");
        User saved = userRepository.findByEmailWithDetails("normal-reg@example.com").orElseThrow();
        assertThat(saved.getRoles()).extracting(r -> r.getName().name()).containsExactly("REQUESTER");
    }

    private BootstrapAdminSeeder newSeeder(String email, String password, String name, String orgName, String secret) throws Exception {
        BootstrapAdminSeeder seeder = new BootstrapAdminSeeder(userRepository, authenticationService);
        setField(seeder, "adminEmail", email);
        setField(seeder, "adminPassword", password);
        setField(seeder, "adminName", name);
        setField(seeder, "organizationName", orgName);
        setField(seeder, "bootstrapSecret", secret);
        return seeder;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        var f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }
}
