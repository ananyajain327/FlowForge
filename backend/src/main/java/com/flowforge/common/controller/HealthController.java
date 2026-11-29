package com.flowforge.common.controller;

import com.flowforge.common.constants.AppConstants;
import com.flowforge.common.response.ApiResponse;
import com.flowforge.common.response.HealthResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;

@Slf4j
@RestController
@RequestMapping(AppConstants.API_V1_PREFIX + "/health")
@RequiredArgsConstructor
@Tag(name = "Health", description = "Backend application and database readiness check")
public class HealthController {

    private final DataSource dataSource;

    @GetMapping
    @Operation(summary = "Check backend and database health")
    public ResponseEntity<ApiResponse<HealthResponse>> checkHealth() {
        String dbStatus = "DOWN";
        String dbProduct = "UNKNOWN";

        try (Connection connection = dataSource.getConnection()) {
            if (connection.isValid(2)) {
                dbStatus = "UP";
                dbProduct = connection.getMetaData().getDatabaseProductName();
            }
        } catch (SQLException ex) {
            log.warn("Database health check failed: {}", ex.getMessage());
        }

        boolean healthy = "UP".equals(dbStatus);
        HealthResponse payload = new HealthResponse(
            healthy ? "UP" : "DEGRADED",
            AppConstants.APPLICATION_NAME,
            dbStatus,
            dbProduct,
            Instant.now()
        );

        HttpStatus httpStatus = healthy ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
        String message = healthy
            ? "FlowForge backend is running"
            : "FlowForge backend is running, but database connection failed";

        return ResponseEntity.status(httpStatus).body(ApiResponse.ok(message, payload));
    }
}
