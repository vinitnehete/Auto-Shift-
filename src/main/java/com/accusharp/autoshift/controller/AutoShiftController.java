package com.accusharp.autoshift.controller;

import com.accusharp.autoshift.dto.AutoShiftRunResponse;
import com.accusharp.autoshift.service.AutoShiftDetectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/auto-shifts")
@RequiredArgsConstructor
public class AutoShiftController {

    private final AutoShiftDetectionService service;

    /**
     * Dry-run by default! Pass dryRun=false to actually write into emp_attendance_shift.
     * Example:
     *   POST http://localhost:8095/api/auto-shifts/run?startDate=2026-11-01&endDate=2026-11-30&dryRun=true
     */
    @PostMapping("/run")
    public ResponseEntity<AutoShiftRunResponse> runAutoShiftDetection(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "true") boolean dryRun,
            @RequestParam(defaultValue = "false") boolean overwriteManual) {
        return ResponseEntity.ok(service.generateShifts(startDate, endDate, dryRun, overwriteManual));
    }

    /**
     * Safely deletes ONLY shifts created by this microservice (assigned_by = AUTO_SHIFT_ENGINE).
     */
    @DeleteMapping("/rollback")
    public ResponseEntity<Map<String, Object>> rollback(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        long deleted = service.rollbackGeneratedShifts(startDate, endDate);
        return ResponseEntity.ok(Map.of(
                "startDate", startDate,
                "endDate", endDate,
                "deletedAutoAssignedShifts", deleted
        ));
    }
}
