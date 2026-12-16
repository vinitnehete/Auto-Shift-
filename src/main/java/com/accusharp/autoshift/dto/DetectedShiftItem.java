package com.accusharp.autoshift.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record DetectedShiftItem(
    String userId,
    LocalDate shiftDate,
    String detectedShiftCode,
    LocalDateTime inTime,
    LocalDateTime outTime,
    Double workedHours,
    String sessionStatus,
    String action // INSERT, UPDATE, SKIPPED_MANUAL, SKIPPED_UNASSIGNED
) {}
