package com.flowforge.auth;

import com.flowforge.auth.dto.AuthResponse;
import com.flowforge.auth.dto.LoginRequest;
import com.flowforge.auth.dto.RegisterRequest;
import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.security.AuthRateLimiter;
import com.flowforge.common.util.ClientIpResolver;
import com.flowforge.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "User registration, login, and JWT session revocation")
public class AuthController {

    private final AuthenticationService authenticationService;
    private final AuthRateLimiter authRateLimiter;
    private final ClientIpResolver clientIpResolver;

    @PostMapping("/bootstrap-admin")
    @Operation(summary = "Bootstrap the very first organization and ADMIN account (only succeeds when zero ADMINs exist)")
    public ResponseEntity<ApiResponse<AuthResponse>> bootstrapFirstAdmin(
        @Valid @RequestBody RegisterRequest request,
        @RequestHeader(value = "X-Bootstrap-Secret", required = false) String bootstrapSecret,
        HttpServletRequest httpRequest
    ) {
        String clientIp = clientIpResolver.resolve(httpRequest);
        authRateLimiter.checkAndAcquire("bootstrap-admin", clientIp, request.email());
        AuthResponse response = authenticationService.bootstrapFirstAdmin(request, bootstrapSecret);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Initial administrator and workspace bootstrapped successfully", response));
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new user account and organization workspace (assigns REQUESTER role)")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
        @Valid @RequestBody RegisterRequest request,
        HttpServletRequest httpRequest
    ) {
        String clientIp = clientIpResolver.resolve(httpRequest);
        authRateLimiter.checkAndAcquire("register", clientIp, request.email());
        AuthResponse response = authenticationService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Account registered successfully", response));
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate with email and password to receive a JWT access token")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
        @Valid @RequestBody LoginRequest request,
        HttpServletRequest httpRequest
    ) {
        String clientIp = clientIpResolver.resolve(httpRequest);
        authRateLimiter.checkAndAcquire("login", clientIp, request.email());
        AuthResponse response = authenticationService.login(request);
        return ResponseEntity.ok(ApiResponse.ok("Login successful", response));
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke the current JWT access token on the server")
    public ResponseEntity<ApiResponse<Void>> logout(
        @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorizationHeader,
        @AuthenticationPrincipal CustomUserDetails principal
    ) {
        authenticationService.logout(authorizationHeader, principal);
        return ResponseEntity.ok(ApiResponse.ok("Logged out and token revoked successfully", null));
    }
}
