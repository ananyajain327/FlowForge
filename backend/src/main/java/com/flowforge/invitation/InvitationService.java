package com.flowforge.invitation;

import com.flowforge.audit.AuditOutcome;
import com.flowforge.auth.dto.AuthResponse;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.event.FlowForgeNotificationEvent;
import com.flowforge.common.exception.BadRequestException;
import com.flowforge.common.exception.ConflictException;
import com.flowforge.common.exception.ResourceNotFoundException;
import com.flowforge.common.response.PageResponse;
import com.flowforge.common.util.NullSafe;
import com.flowforge.common.util.PaginationUtils;
import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.department.DepartmentStatus;
import com.flowforge.notification.NotificationPriority;
import com.flowforge.notification.NotificationType;
import com.flowforge.invitation.dto.AcceptInvitationRequest;
import com.flowforge.invitation.dto.CreateInvitationRequest;
import com.flowforge.invitation.dto.InvitationResponse;
import com.flowforge.invitation.dto.InvitationValidationResponse;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class InvitationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Map<String, String> ALLOWED_SORT_FIELDS = Map.of(
            "email", "email",
            "status", "status",
            "expiresAt", "expiresAt",
            "createdAt", "createdAt");

    private final InvitationRepository invitationRepository;
    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final ApplicationEventPublisher eventPublisher;

    @Value("${flowforge.invitation.expiration-hours:72}")
    private long expirationHours;

    @Value("${flowforge.invitation.allow-admin-role:false}")
    private boolean allowAdminRole;

    @Value("${flowforge.frontend.base-url:http://127.0.0.1:5500}")
    private String frontendBaseUrl;

    @Transactional
    public InvitationResponse createInvitation(CustomUserDetails principal, CreateInvitationRequest request) {
        UUID organizationId = principal.getOrganizationId();

        if (request.role() == RoleName.ADMIN && !allowAdminRole) {
            throw new AccessDeniedException(
                    "Invitations cannot grant the ADMIN role unless explicitly authorized");
        }

        Organization organization = organizationRepository.findById(NullSafe.uuid(organizationId))
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        if (organization.getStatus() != OrganizationStatus.ACTIVE) {
            throw new BadRequestException("Cannot create invitations for a suspended organization");
        }

        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw new ConflictException("A user with this email address already exists");
        }

        Instant now = Instant.now();
        invitationRepository.markExpiredInvitations(organizationId, now);

        if (invitationRepository.existsByOrganizationIdAndEmailIgnoreCaseAndStatus(
                organizationId, request.email(), InvitationStatus.PENDING)) {
            throw new ConflictException("An active pending invitation already exists for this email address");
        }

        Department department = null;
        if (request.departmentId() != null) {
            department = departmentRepository.findByIdAndOrganizationId(request.departmentId(), organizationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Department not found in your organization"));
            if (department.getStatus() != DepartmentStatus.ACTIVE) {
                throw new BadRequestException("Cannot assign an invitation to an inactive department");
            }
        }

        Role role = roleRepository.findByName(request.role())
                .orElseThrow(() -> new BadRequestException("Requested role was not found: " + request.role()));

        User invitedBy = userRepository.findByIdAndOrganizationId(principal.getId(), organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated inviter user not found"));

        String rawToken = generateSecureToken();
        String tokenHash = hashToken(rawToken);
        long safeHours = Math.max(1L, expirationHours);

        Invitation invitation = new Invitation();
        invitation.setOrganization(organization);
        invitation.setDepartment(department);
        invitation.setRole(role);
        invitation.setInvitedBy(invitedBy);
        invitation.setEmail(request.email());
        invitation.setTokenHash(tokenHash);
        invitation.setStatus(InvitationStatus.PENDING);
        invitation.setExpiresAt(now.plus(safeHours, ChronoUnit.HOURS));

        Invitation saved = invitationRepository.save(invitation);
        String devLink = buildDevInvitationLink(rawToken);
        log.info("Created invitation id={} email={} orgId={} role={} (deliveryMode=DEV_PREVIEW)",
                saved.getId(), saved.getEmail(), organizationId, role.getName());

        NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
                .organizationId(organizationId)
                .recipientEmail(saved.getEmail())
                .recipientName(saved.getEmail())
                .type(NotificationType.USER_INVITED)
                .priority(NotificationPriority.NORMAL)
                .title("You are invited to join " + organization.getName())
                .message("You have been invited as " + role.getName().name()
                        + ". Use the link below to activate your account.")
                .actionUrl(devLink)
                .emailTemplate("INVITATION")
                .emailSubject("Invitation to join " + organization.getName() + " on FlowForge")
                .dedupKey("invite:" + saved.getId())
                .sendEmail(true)
                .build());

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
                .organizationId(organizationId)
                .actorUserId(principal.getId())
                .actorName(invitedBy.getFullName())
                .actorRole(principal.getAuthorities().toString())
                .departmentId(department != null ? department.getId() : null)
                .departmentName(department != null ? department.getName() : null)
                .action("USER_INVITED")
                .entityType("INVITATION")
                .entityId(saved.getId().toString())
                .entityDisplay(saved.getEmail())
                .outcome(AuditOutcome.SUCCESS)
                .newState("role=" + role.getName().name())
                .build());

        return toResponse(saved, "DEV_PREVIEW", devLink, rawToken);
    }

    @Transactional
    public PageResponse<InvitationResponse> listInvitations(
            UUID organizationId,
            String search,
            InvitationStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        invitationRepository.markExpiredInvitations(organizationId, Instant.now());

        Pageable pageable = PaginationUtils.buildPageable(
                page, size, sortBy, sortDir, ALLOWED_SORT_FIELDS, "createdAt", Sort.Direction.DESC);
        String normalizedSearch = PaginationUtils.normalizeSearch(search);

        Page<Invitation> invitePage = invitationRepository.searchInvitations(
                organizationId, status, normalizedSearch, pageable);
        return PageResponse.from(invitePage.map(inv -> toResponse(inv, null, null, null)));
    }

    @Transactional
    public InvitationValidationResponse validateInvitation(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BadRequestException("Invitation token is required");
        }

        Invitation invitation = invitationRepository.findByTokenHashWithDetails(hashToken(rawToken.trim()))
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found or invalid"));

        Instant now = Instant.now();
        if (invitation.getStatus() == InvitationStatus.PENDING && !invitation.getExpiresAt().isAfter(now)) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            invitation = invitationRepository.save(invitation);
        }

        boolean orgActive = invitation.getOrganization().getStatus() == OrganizationStatus.ACTIVE;
        boolean valid = invitation.getStatus() == InvitationStatus.PENDING && orgActive;

        String message;
        if (!orgActive) {
            message = "This organization is currently suspended";
        } else {
            message = switch (invitation.getStatus()) {
                case PENDING -> "Invitation is valid";
                case ACCEPTED -> "This invitation has already been accepted";
                case EXPIRED -> "This invitation has expired";
                case REVOKED -> "This invitation has been revoked";
            };
        }

        return new InvitationValidationResponse(
                valid,
                invitation.getStatus(),
                invitation.getEmail(),
                invitation.getOrganization().getId(),
                invitation.getOrganization().getName(),
                invitation.getDepartment() != null ? invitation.getDepartment().getId() : null,
                invitation.getDepartment() != null ? invitation.getDepartment().getName() : null,
                invitation.getRole().getName().name(),
                invitation.getExpiresAt(),
                message);
    }

    @Transactional
    public AuthResponse acceptInvitation(AcceptInvitationRequest request) {
        if (!request.password().equals(request.confirmPassword())) {
            throw new BadRequestException("Password and confirm password do not match");
        }

        Invitation invitation = invitationRepository.findByTokenHashWithDetails(hashToken(request.token()))
                .orElseThrow(() -> new ResourceNotFoundException("Invalid invitation token"));

        if (invitation.getStatus() == InvitationStatus.ACCEPTED) {
            throw new ConflictException("This invitation has already been accepted");
        }
        if (invitation.getStatus() == InvitationStatus.REVOKED) {
            throw new BadRequestException("This invitation has been revoked");
        }
        if (invitation.getStatus() == InvitationStatus.EXPIRED || !invitation.getExpiresAt().isAfter(Instant.now())) {
            throw new BadRequestException("This invitation has expired");
        }

        Organization organization = invitation.getOrganization();
        if (organization.getStatus() != OrganizationStatus.ACTIVE) {
            throw new BadRequestException("Cannot join a suspended organization");
        }

        Role assignedRole = invitation.getRole();
        if (assignedRole.getName() == RoleName.ADMIN && !allowAdminRole) {
            throw new AccessDeniedException("This invitation role is not permitted");
        }

        if (userRepository.existsByEmailIgnoreCase(invitation.getEmail())) {
            throw new ConflictException("An account with this email address already exists");
        }

        Department department = invitation.getDepartment();
        if (department != null && department.getStatus() != DepartmentStatus.ACTIVE) {
            department = null;
        }

        User newUser = new User();
        newUser.setOrganization(organization);
        newUser.setDepartment(department);
        newUser.setFullName(request.fullName());
        newUser.setEmail(invitation.getEmail());
        newUser.setPasswordHash(passwordEncoder.encode(request.password()));
        newUser.setActive(true);
        newUser.getRoles().add(assignedRole);

        User savedUser = userRepository.save(newUser);

        invitation.setStatus(InvitationStatus.ACCEPTED);
        invitation.setAcceptedAt(Instant.now());
        invitationRepository.save(invitation);

        if (invitation.getInvitedBy() != null) {
            NullSafe.publish(eventPublisher, FlowForgeNotificationEvent.builder()
                    .organizationId(organization.getId())
                    .recipientUserId(invitation.getInvitedBy().getId())
                    .recipientEmail(invitation.getInvitedBy().getEmail())
                    .recipientName(invitation.getInvitedBy().getFullName())
                    .type(NotificationType.USER_INVITATION_ACCEPTED)
                    .priority(NotificationPriority.NORMAL)
                    .title("Invitation accepted")
                    .message(savedUser.getFullName() + " (" + savedUser.getEmail() + ") accepted your invitation.")
                    .actionUrl("/pages/users.html")
                    .dedupKey("invite-accepted:" + invitation.getId())
                    .sendEmail(true)
                    .build());
        }

        NullSafe.publish(eventPublisher, FlowForgeAuditEvent.builder()
                .organizationId(organization.getId())
                .actorUserId(savedUser.getId())
                .actorName(savedUser.getFullName())
                .actorRole(assignedRole.getName().name())
                .departmentId(department != null ? department.getId() : null)
                .departmentName(department != null ? department.getName() : null)
                .action("INVITATION_ACCEPTED")
                .entityType("USER")
                .entityId(savedUser.getId().toString())
                .entityDisplay(savedUser.getEmail())
                .outcome(AuditOutcome.SUCCESS)
                .build());

        log.info("Accepted invitation id={} created userId={} orgId={} role={}",
                invitation.getId(), savedUser.getId(), organization.getId(), assignedRole.getName());

        CustomUserDetails principal = new CustomUserDetails(savedUser);
        String accessToken = jwtService.generateToken(principal);
        long expiresInMs = jwtService.getExpirationMs();
        return new AuthResponse(
                accessToken,
                "Bearer",
                expiresInMs,
                Instant.now().plusMillis(expiresInMs),
                UserProfileService.toResponse(savedUser));
    }

    @Transactional
    public InvitationResponse revokeInvitation(UUID organizationId, UUID invitationId) {
        Invitation invitation = invitationRepository.findByIdAndOrganizationIdWithDetails(invitationId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found"));

        if (invitation.getStatus() == InvitationStatus.ACCEPTED) {
            throw new BadRequestException("An accepted invitation cannot be revoked");
        }
        if (invitation.getStatus() == InvitationStatus.EXPIRED || !invitation.getExpiresAt().isAfter(Instant.now())) {
            throw new BadRequestException("An expired invitation cannot be revoked");
        }
        if (invitation.getStatus() == InvitationStatus.REVOKED) {
            throw new BadRequestException("Invitation is already revoked");
        }

        invitation.setStatus(InvitationStatus.REVOKED);
        Invitation saved = invitationRepository.save(invitation);
        log.info("Revoked invitation id={} orgId={}", invitationId, organizationId);
        return toResponse(saved, null, null, null);
    }

    private String buildDevInvitationLink(String rawToken) {
        String base = frontendBaseUrl == null ? "http://127.0.0.1:5500" : frontendBaseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/pages/accept-invite.html?token=" + rawToken;
    }

    private static String generateSecureToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    private static InvitationResponse toResponse(
            Invitation invitation,
            String deliveryMode,
            String devInvitationLink,
            String devInvitationToken) {
        return new InvitationResponse(
                invitation.getId(),
                invitation.getEmail(),
                invitation.getOrganization().getId(),
                invitation.getOrganization().getName(),
                invitation.getDepartment() != null ? invitation.getDepartment().getId() : null,
                invitation.getDepartment() != null ? invitation.getDepartment().getName() : null,
                invitation.getRole().getName().name(),
                invitation.getStatus(),
                invitation.getInvitedBy().getId(),
                invitation.getInvitedBy().getFullName(),
                invitation.getExpiresAt(),
                invitation.getAcceptedAt(),
                invitation.getCreatedAt(),
                deliveryMode,
                devInvitationLink,
                devInvitationToken);
    }
}
