package com.flowforge.auth;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.audit.service.AuditService;
import com.flowforge.auth.dto.AuthResponse;
import com.flowforge.auth.dto.LoginRequest;
import com.flowforge.auth.dto.RegisterRequest;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ConflictException;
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
import org.springframework.security.access.AccessDeniedException;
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

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthenticationService {

    private static final String BEARER_PREFIX = "Bearer ";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    private final OrganizationRepository organizationRepository;
    private final RevokedTokenRepository revokedTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    @Value("${flowforge.bootstrap.secret:}")
    private String bootstrapSecret;

    @Transactional
    public AuthResponse bootstrapFirstAdmin(RegisterRequest request, String providedSecret) {
        if (userRepository.countByRoles_Name(RoleName.ADMIN) > 0) {
            throw new ConflictException("An administrator account already exists. Use invitations to add more admins.");
        }
        if (bootstrapSecret != null && !bootstrapSecret.isBlank()) {
            byte[] expected = bootstrapSecret.trim().getBytes(StandardCharsets.UTF_8);
            byte[] actual = (providedSecret == null ? "" : providedSecret.trim()).getBytes(StandardCharsets.UTF_8);
            if (!MessageDigest.isEqual(expected, actual)) {
                throw new AccessDeniedException("Invalid or missing bootstrap secret.");
            }
        }
        if (!request.password().equals(request.confirmPassword())) {
            throw new BadRequestException("Password and confirm password do not match");
        }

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
        log.info("Bootstrapped first ADMIN user id={} in organization id={}", savedUser.getId(), savedOrg.getId());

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
        if (!request.password().equals(request.confirmPassword())) {
            throw new BadRequestException("Password and confirm password do not match");
        }

        String normalizedEmail = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email address already exists");
        }

        Organization organization = new Organization();
        organization.setName(request.organizationName().trim());
        organization.setSlug(generateUniqueSlug(request.organizationName()));
        organization.setStatus(OrganizationStatus.ACTIVE);
        Organization savedOrg = organizationRepository.save(organization);

        // Self-registration always assigns REQUESTER on the server; never allow self-assigned ADMIN.
        Role defaultRole = roleRepository.findByName(RoleName.REQUESTER)
            .orElseThrow(() -> new IllegalStateException("Default REQUESTER role not seeded"));

        User user = new User();
        user.setOrganization(savedOrg);
        user.setFullName(request.fullName().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setActive(true);
        user.getRoles().add(defaultRole);

        User savedUser = userRepository.save(user);
        log.info("Registered new user id={} in organization id={} with role={}",
            savedUser.getId(), savedOrg.getId(), RoleName.REQUESTER);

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
