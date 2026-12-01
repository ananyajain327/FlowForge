package com.flowforge.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowforge.audit.AuditOutcome;
import com.flowforge.audit.service.AuditService;
import com.flowforge.common.event.FlowForgeAuditEvent;
import com.flowforge.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;
    private final AuditService auditService;

    @Override
    public void handle(
        HttpServletRequest request,
        HttpServletResponse response,
        AccessDeniedException accessDeniedException
    ) throws IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails principal) {
            try {
                auditService.recordStandalone(FlowForgeAuditEvent.builder()
                    .organizationId(principal.getOrganizationId())
                    .actorUserId(principal.getId())
                    .actorName(principal.getUsername())
                    .actorRole(principal.getAuthorities().toString())
                    .action("UNAUTHORIZED_ACCESS")
                    .entityType("SECURITY")
                    .entityDisplay(request.getMethod() + " " + request.getRequestURI())
                    .outcome(AuditOutcome.DENIED)
                    .reason(accessDeniedException.getMessage())
                    .build());
            } catch (Exception ignored) {
                // Never block 403 response if audit persistence fails
            }
        }
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiResponse<Void> body = ApiResponse.error(
            "You do not have permission to perform this action",
            "FORBIDDEN"
        );
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
