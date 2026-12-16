package com.accusharp.autoshift.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record AutoShiftRunResponse(
    LocalDate startDate,
    LocalDate endDate,
    boolean dryRun,
    int rawPunchesRead,
    int cleanPunchesAfterDebounce,
    int totalDetectedSessions,
    int insertedCount,
    int updatedCount,
    int skippedManualCount,
    int unassignedCount,
    Map<String, Long> shiftCounts,
    List<DetectedShiftItem> items
) {}
