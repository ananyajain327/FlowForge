package com.flowforge.auth;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.audit.service.AuditService;
import com.flowforge.auth.dto.AuthResponse;
import com.flowforge.auth.dto.LoginRequest;
import com.flowforge.auth.dto.RegisterRequest;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ConflictException;
import com.flowforge.common.exception.ForbiddenActionException;
import com.flowforge.common.exception.InvalidCredentialsException;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.SlugUtils;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.organization.OrganizationStatus;
import com.flowforge.security.CustomUserDetails;
import com.flowforge.security.JwtService;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserProfileService;
import com.flowforge.user.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthenticationService {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final Pattern STRONG_PASSWORD =
        Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$");

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final OrganizationRepository organizationRepository;
    private final RevokedTokenRepository revokedTokenRepository;
    private final BootstrapGuardRepository bootstrapGuardRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    @Value("${flowforge.bootstrap.enabled:false}")
    private boolean bootstrapEnabled;

    @Value("${flowforge.bootstrap.secret:}")
    private String bootstrapSecret;

    @Transactional
    public AuthResponse bootstrapFirstAdmin(RegisterRequest request, String providedSecret) {
        if (!bootstrapEnabled) {
            throw new ForbiddenActionException("Bootstrap is not available.");
        }
        if (bootstrapSecret == null || bootstrapSecret.isBlank()) {
            throw new ForbiddenActionException("Bootstrap is not available.");
        }

        bootstrapGuardRepository.findSingletonForUpdate()
            .orElseThrow(() -> new ForbiddenActionException("Bootstrap is not available."));

        if (userRepository.countByRoles_Name(RoleName.ADMIN) > 0) {
            throw new ForbiddenActionException("Bootstrap is not available.");
        }

        byte[] expected = bootstrapSecret.trim().getBytes(StandardCharsets.UTF_8);
        byte[] actual = (providedSecret == null ? "" : providedSecret.trim()).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, actual)) {
            throw new ForbiddenActionException("Bootstrap is not available.");
        }

        validateRegistrationRequest(request);

        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email address already exists");
        }

        Organization organization = new Organization();
        organization.setName(request.organizationName().trim());
        organization.setSlug(generateUniqueSlug(request.organizationName()));
        organization.setStatus(OrganizationStatus.ACTIVE);
        Organization savedOrg = organizationRepository.save(organization);

        Role adminRole = roleRepository.findByName(RoleName.ADMIN)
            .orElseThrow(() -> new IllegalStateException("Default ADMIN role not seeded"));

        User user = new User();
        user.setOrganization(savedOrg);
        user.setFullName(request.fullName().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setActive(true);
        user.getRoles().add(adminRole);

        User savedUser = userRepository.save(user);
        log.info("Bootstrapped initial ADMIN for organization id={}", savedOrg.getId());

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(savedOrg.getId())
            .actorUserId(savedUser.getId())
            .actorName(savedUser.getFullName())
            .actorRole("[ROLE_ADMIN]")
            .action("ADMIN_BOOTSTRAPPED")
            .entityType("USER")
            .entityId(savedUser.getId().toString())
            .entityDisplay(savedUser.getEmail())
            .outcome(AuditOutcome.SUCCESS)
            .build());

        CustomUserDetails principal = new CustomUserDetails(savedUser);
        return buildAuthResponse(principal, savedUser);
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        validateRegistrationRequest(request);

        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email address already exists");
        }

        Organization organization = new Organization();
        organization.setName(request.organizationName().trim());
        organization.setSlug(generateUniqueSlug(request.organizationName()));
        organization.setStatus(OrganizationStatus.ACTIVE);
        Organization savedOrg = organizationRepository.save(organization);

        // Self-registration creates a new workspace and assigns the creator as its initial ADMIN.
        // Role is assigned server-side only; the request cannot supply role or organization identifiers.
        Role adminRole = roleRepository.findByName(RoleName.ADMIN)
            .orElseThrow(() -> new IllegalStateException("Default ADMIN role not seeded"));

        User user = new User();
        user.setOrganization(savedOrg);
        user.setFullName(request.fullName().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setActive(true);
        user.getRoles().add(adminRole);

        User savedUser = userRepository.save(user);
        log.info("Registered new workspace owner userId={} organizationId={}", savedUser.getId(), savedOrg.getId());

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(savedOrg.getId())
            .actorUserId(savedUser.getId())
            .actorName(savedUser.getFullName())
            .actorRole("[ROLE_ADMIN]")
            .action("ORGANIZATION_OWNER_CREATED")
            .entityType("ORGANIZATION")
            .entityId(savedOrg.getId().toString())
            .entityDisplay(savedOrg.getName())
            .outcome(AuditOutcome.SUCCESS)
            .newState("ownerUserId=" + savedUser.getId() + ",role=ADMIN")
            .build());

        CustomUserDetails principal = new CustomUserDetails(savedUser);
        return buildAuthResponse(principal, savedUser);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = normalizeEmail(request.email());
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
            );
        } catch (AuthenticationException ex) {
            try {
                userRepository.findByEmailIgnoreCase(normalizedEmail).ifPresent(failedUser ->
                    auditService.recordStandalone(FlowForgeAuditEvent.builder()
                        .organizationId(failedUser.getOrganization().getId())
                        .actorUserId(failedUser.getId())
                        .actorName(failedUser.getFullName())
                        .action("LOGIN_FAILURE")
                        .entityType("AUTH")
                        .entityId(failedUser.getId().toString())
                        .entityDisplay(normalizedEmail)
                        .outcome(AuditOutcome.FAILURE)
                        .reason("Invalid credentials")
                        .build())
                );
            } catch (Exception auditEx) {
                log.warn("Failed to record LOGIN_FAILURE audit event for {}: {}", normalizedEmail, auditEx.getMessage());
            }
            throw new InvalidCredentialsException("Invalid email or password");
        }

        CustomUserDetails principal = (CustomUserDetails) authentication.getPrincipal();
        User user = userRepository.findByIdWithDetails(principal.getId())
            .orElseThrow(() -> new InvalidCredentialsException("Invalid email or password"));

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
            .organizationId(principal.getOrganizationId())
            .actorUserId(principal.getId())
            .actorName(user.getFullName())
            .actorRole(principal.getAuthorities().toString())
            .departmentId(user.getDepartment() != null ? user.getDepartment().getId() : null)
            .departmentName(user.getDepartment() != null ? user.getDepartment().getName() : null)
            .action("LOGIN_SUCCESS")
            .entityType("AUTH")
            .entityId(user.getId().toString())
            .entityDisplay(user.getEmail())
            .outcome(AuditOutcome.SUCCESS)
            .build());

        log.info("User authenticated id={} orgId={}", principal.getId(), principal.getOrganizationId());
        return buildAuthResponse(principal, user);
    }

    @Transactional
    public void logout(String authorizationHeader, CustomUserDetails principal) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            return;
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            return;
        }
        try {
            Claims claims = jwtService.parseAndValidate(token);
            String jti = claims.getId();
            if (jti != null && !revokedTokenRepository.existsByJti(jti)) {
                RevokedToken revoked = new RevokedToken();
                revoked.setJti(jti);
                revoked.setUserId(principal.getId());
                revoked.setExpiresAt(claims.getExpiration().toInstant());
                revokedTokenRepository.save(revoked);
                log.info("Revoked JWT jti={} for userId={}", jti, principal.getId());
            }
            NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
                .organizationId(principal.getOrganizationId())
                .actorUserId(principal.getId())
                .actorName(principal.getUsername())
                .actorRole(principal.getAuthorities().toString())
                .action("LOGOUT")
                .entityType("AUTH")
                .entityId(principal.getId().toString())
                .entityDisplay(principal.getUsername())
                .outcome(AuditOutcome.SUCCESS)
                .build());
        } catch (JwtException ex) {
            log.debug("Ignoring invalid token during logout: {}", ex.getMessage());
        }
    }

    private void validateRegistrationRequest(RegisterRequest request) {
        if (request == null) {
            throw new BadRequestException("Registration request is required");
        }
        if (request.fullName() == null || request.fullName().trim().length() < 2 || request.fullName().trim().length() > 150) {
            throw new BadRequestException("Full name must be between 2 and 150 characters");
        }
        if (request.organizationName() == null || request.organizationName().trim().length() < 2 || request.organizationName().trim().length() > 150) {
            throw new BadRequestException("Organization name must be between 2 and 150 characters");
        }
        if (request.email() == null || request.email().trim().isEmpty() || request.email().trim().length() > 190 || !request.email().contains("@")) {
            throw new BadRequestException("A valid email address is required");
        }
        if (request.password() == null || request.confirmPassword() == null) {
            throw new BadRequestException("Password and confirm password are required");
        }
        if (request.password().length() < 8 || request.password().length() > 100 || !STRONG_PASSWORD.matcher(request.password()).matches()) {
            throw new BadRequestException("Password must be 8-100 characters and include uppercase, lowercase, and a digit");
        }
        if (!request.password().equals(request.confirmPassword())) {
            throw new BadRequestException("Password and confirm password do not match");
        }
    }

    private AuthResponse buildAuthResponse(CustomUserDetails principal, User user) {
        String token = jwtService.generateToken(principal);
        long expiresInMs = jwtService.getExpirationMs();
        Instant expiresAt = Instant.now().plusMillis(expiresInMs);
        return new AuthResponse(
            token,
            "Bearer",
            expiresInMs,
            expiresAt,
            UserProfileService.toResponse(user)
        );
    }

    private String normalizeEmail(String rawEmail) {
        return rawEmail.trim().toLowerCase(Locale.ROOT);
    }

    private String generateUniqueSlug(String organizationName) {
        String base = SlugUtils.toSlugBase(organizationName, "org", 80);
        if (!organizationRepository.existsBySlugIgnoreCase(base)) {
            return base;
        }
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return base + "-" + suffix;
    }
}
