package com.flowforge.task.dto;

import java.util.UUID;

public record TaskDelegationCandidateResponse(
    UUID id,
    String fullName,
    String email
) {}
