package com.flowforge.ai.service;

import com.flowforge.ai.config.AiProperties;
import com.flowforge.ai.dto.AiStatusResponse;
import com.flowforge.ai.dto.AiUsageLogDto;
import com.flowforge.ai.dto.AiUsageSummaryResponse;
import com.flowforge.ai.dto.AiUsageSummaryResponse.FeatureCountDto;
import com.flowforge.ai.repository.AiUsageLogRepository;
import com.flowforge.common.util.NullSafe;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AiUsageService {

    private final AiProperties properties;
    private final AiUsageLogRepository usageLogRepository;

    public AiStatusResponse getStatus() {
        boolean mockActive = "mock".equalsIgnoreCase(properties.getProvider())
            || (!properties.hasApiKey() && properties.isMockEnabled());
        return new AiStatusResponse(
            properties.isEnabled(),
            mockActive ? "mock" : properties.getProvider(),
            mockActive ? "mock-copilot-v1" : properties.getModel(),
            properties.hasApiKey(),
            mockActive,
            properties.getRateLimitPerMinute()
        );
    }

    @Transactional(readOnly = true)
    public AiUsageSummaryResponse getUsageAnalytics(UUID organizationId) {
        UUID orgId = NullSafe.uuid(organizationId);
        long total = usageLogRepository.countByOrganizationId(orgId);
        long failed = usageLogRepository.countByOrganizationIdAndSuccessFalse(orgId);
        long tokens = usageLogRepository.sumTotalTokensByOrganizationId(orgId);
        List<FeatureCountDto> byFeature = usageLogRepository.countByFeatureType(orgId).stream()
            .map(row -> new FeatureCountDto((String) row[0], ((Number) row[1]).longValue()))
            .toList();

        return new AiUsageSummaryResponse(
            total,
            failed,
            tokens,
            false,
            "Provider billing/cost data is not returned by this integration; token counts are tracked where reported by the provider.",
            byFeature
        );
    }

    @Transactional(readOnly = true)
    public Page<AiUsageLogDto> getUsageLogs(UUID organizationId, Pageable pageable) {
        return usageLogRepository.findByOrganizationIdOrderByCreatedAtDesc(
            NullSafe.uuid(organizationId),
            NullSafe.pageable(pageable)
        ).map(AiUsageLogDto::from);
    }
}
