package com.flowforge.auth;

import com.flowforge.auth.dto.RegisterRequest;
import com.flowforge.user.RoleName;
import com.flowforge.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Optional environment-driven first-admin bootstrapper.
 * Runs only when BOOTSTRAP_ADMIN_EMAIL & BOOTSTRAP_ADMIN_PASSWORD are set and zero ADMIN users exist.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BootstrapAdminSeeder implements ApplicationRunner {

    private final UserRepository userRepository;
    private final AuthenticationService authenticationService;

    @Value("${flowforge.bootstrap.admin-email:}")
    private String adminEmail;

    @Value("${flowforge.bootstrap.admin-password:}")
    private String adminPassword;

    @Value("${flowforge.bootstrap.admin-name:FlowForge Admin}")
    private String adminName;

    @Value("${flowforge.bootstrap.organization-name:FlowForge Workspace}")
    private String organizationName;

    @Value("${flowforge.bootstrap.secret:}")
    private String bootstrapSecret;

    @Override
    public void run(ApplicationArguments args) {
        if (adminEmail == null || adminEmail.isBlank() || adminPassword == null || adminPassword.isBlank()) {
            return;
        }
        if (userRepository.countByRoles_Name(RoleName.ADMIN) > 0) {
            return;
        }
        RegisterRequest req = new RegisterRequest(
            adminName,
            adminEmail,
            adminPassword,
            adminPassword,
            organizationName
        );
        authenticationService.bootstrapFirstAdmin(req, bootstrapSecret);
        log.info("Seeded initial ADMIN account from environment configuration.");
    }
}
