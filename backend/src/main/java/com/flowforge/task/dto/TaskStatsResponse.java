package com.flowforge.task.dto;

public record TaskStatsResponse(
    long totalOpenInScope,
    long myAssignedPending,
    long myInProgress,
    long eligibleUnassigned,
    long highPriorityOpen,
    long overdueOpen,
    long completedByMe
) {}
