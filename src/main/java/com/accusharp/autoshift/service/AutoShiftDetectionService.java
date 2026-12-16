package com.accusharp.autoshift.service;

import com.accusharp.autoshift.dto.AutoShiftRunResponse;
import com.accusharp.autoshift.dto.DetectedShiftItem;
import com.accusharp.autoshift.entity.DeviceLog;
import com.accusharp.autoshift.entity.Shift;
import com.accusharp.autoshift.entity.ShiftSchedule;
import com.accusharp.autoshift.repository.DeviceLogRepository;
import com.accusharp.autoshift.repository.ShiftRepository;
import com.accusharp.autoshift.repository.ShiftScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AutoShiftDetectionService {

    private final DeviceLogRepository deviceLogRepository;
    private final ShiftRepository shiftRepository;
    private final ShiftScheduleRepository shiftScheduleRepository;

    @Value("${autoshift.assigned-by:AUTO_SHIFT_ENGINE}")
    private String assignedByTag;

    @Value("${autoshift.debounce-seconds:300}")
    private long debounceSeconds;

    @Value("${autoshift.code.morning:MORNING}")
    private String morningCode;

    @Value("${autoshift.code.general:GENERAL}")
    private String generalCode;

    @Value("${autoshift.code.afternoon:EVENING}")
    private String afternoonCode;

    @Value("${autoshift.code.night:NIGHT}")
    private String nightCode;

    private record ShiftTemplate(String key, String dbShiftCode, LocalTime start, int preMins, int postMins, int maxHours) {}

    private static class SessionState {
        String userId;
        LocalDate workDate;
        String dbShiftCode;
        LocalDateTime inTime;
        LocalDateTime outTime;
        int maxHours;
        String status;
    }

    /**
     * Reads device_logs with a 1-day lookback and 1-day lookahead buffer so cross-midnight
     * night shifts on the first and last days of the range pair cleanly.
     *
     * When dryRun = true, no database writes are performed.
     */
    @Transactional
    public AutoShiftRunResponse generateShifts(LocalDate startDate, LocalDate endDate,
                                               boolean dryRun, boolean overwriteManual) {
        List<ShiftTemplate> templates = List.of(
            new ShiftTemplate("MORNING",   morningCode,   LocalTime.of(7, 0),  90, 90,  15),
            new ShiftTemplate("GENERAL",   generalCode,   LocalTime.of(9, 0),  30, 90,  15),
            new ShiftTemplate("AFTERNOON", afternoonCode, LocalTime.of(11, 0), 30, 180, 15),
            new ShiftTemplate("NIGHT",     nightCode,     LocalTime.of(19, 0), 25, 210, 14)
        );

        // Resolve Shift entities from Accusharp's `shift` table
        Map<String, Shift> shiftByCode = new HashMap<>();
        for (ShiftTemplate t : templates) {
            Shift s = shiftRepository.findFirstByShiftCodeIgnoreCaseAndCompanyIdIsNull(t.dbShiftCode())
                    .or(() -> shiftRepository.findFirstByShiftCodeIgnoreCase(t.dbShiftCode()))
                    .orElseThrow(() -> new IllegalStateException(
                        "Shift code '" + t.dbShiftCode() + "' not found in `shift` table. Check application.properties."));
            shiftByCode.put(t.dbShiftCode(), s);
        }

        // Fetch raw logs with +/- 1 day buffer for cross-midnight continuity
        LocalDateTime fetchFrom = startDate.minusDays(1).atStartOfDay();
        LocalDateTime fetchTo = endDate.plusDays(1).atTime(LocalTime.MAX);
        List<DeviceLog> rawLogs = deviceLogRepository
                .findByLogDateBetweenOrderByUserIdAscLogDateAscDeviceLogIdAsc(fetchFrom, fetchTo);

        // Normalize duplicate numeric/SE-prefixed IDs (e.g., 10301 -> SE10301)
        Set<String> allUserIds = rawLogs.stream().map(DeviceLog::getUserId).collect(Collectors.toSet());
        Map<String, List<DeviceLog>> grouped = new LinkedHashMap<>();
        for (DeviceLog dl : rawLogs) {
            String canonicalId = normalizeUserId(dl.getUserId(), allUserIds);
            grouped.computeIfAbsent(canonicalId, k -> new ArrayList<>()).add(dl);
        }

        // Sort & debounce per employee, then run the 4-shift state machine
        int cleanCount = 0;
        List<SessionState> allSessions = new ArrayList<>();

        for (Map.Entry<String, List<DeviceLog>> entry : grouped.entrySet()) {
            String userId = entry.getKey();
            List<DeviceLog> empLogs = entry.getValue();
            empLogs.sort(Comparator.comparing(DeviceLog::getLogDate).thenComparing(DeviceLog::getDeviceLogId));

            List<LocalDateTime> cleanPunches = new ArrayList<>();
            LocalDateTime lastKept = null;
            for (DeviceLog dl : empLogs) {
                if (lastKept == null || Duration.between(lastKept, dl.getLogDate()).getSeconds() >= debounceSeconds) {
                    cleanPunches.add(dl.getLogDate());
                    lastKept = dl.getLogDate();
                }
            }
            cleanCount += cleanPunches.size();
            allSessions.addAll(runStateMachine(userId, cleanPunches, templates));
        }

        // Filter to requested [startDate, endDate] and upsert into emp_attendance_shift
        int inserted = 0, updated = 0, skippedManual = 0, unassigned = 0;
        List<DetectedShiftItem> items = new ArrayList<>();
        Map<String, Long> shiftCounts = new TreeMap<>();

        for (SessionState s : allSessions) {
            if (s.workDate.isBefore(startDate) || s.workDate.isAfter(endDate)) {
                continue;
            }

            Double workedHours = s.outTime != null
                    ? Math.round((Duration.between(s.inTime, s.outTime).toMinutes() / 60.0) * 100.0) / 100.0
                    : null;

            if ("UNASSIGNED".equals(s.dbShiftCode)) {
                unassigned++;
                shiftCounts.merge("UNASSIGNED", 1L, Long::sum);
                items.add(new DetectedShiftItem(s.userId, s.workDate, "UNASSIGNED", s.inTime, s.outTime,
                        workedHours, s.status, "SKIPPED_UNASSIGNED"));
                continue;
            }

            shiftCounts.merge(s.dbShiftCode, 1L, Long::sum);
            Shift targetShift = shiftByCode.get(s.dbShiftCode);
            Optional<ShiftSchedule> existingOpt = shiftScheduleRepository.findByUserIdAndShiftDate(s.userId, s.workDate);

            String action;
            if (existingOpt.isPresent()) {
                ShiftSchedule existing = existingOpt.get();
                boolean isManual = existing.getAssignedBy() != null && !assignedByTag.equals(existing.getAssignedBy());
                if (isManual && !overwriteManual) {
                    skippedManual++;
                    action = "SKIPPED_MANUAL";
                } else {
                    updated++;
                    action = "UPDATE";
                    if (!dryRun) {
                        existing.setShift(targetShift);
                        existing.setWeekOff(false);
                        existing.setAssignedBy(assignedByTag);
                        shiftScheduleRepository.save(existing);
                    }
                }
            } else {
                inserted++;
                action = "INSERT";
                if (!dryRun) {
                    ShiftSchedule schedule = ShiftSchedule.builder()
                            .userId(s.userId)
                            .shiftDate(s.workDate)
                            .shift(targetShift)
                            .weekOff(false)
                            .assignedBy(assignedByTag)
                            .build();
                    shiftScheduleRepository.save(schedule);
                }
            }

            items.add(new DetectedShiftItem(s.userId, s.workDate, s.dbShiftCode, s.inTime, s.outTime,
                    workedHours, s.status, action));
        }

        log.info("Auto-shift run complete: range=[{}..{}], dryRun={}, raw={}, clean={}, inserted={}, updated={}, skippedManual={}, unassigned={}",
                startDate, endDate, dryRun, rawLogs.size(), cleanCount, inserted, updated, skippedManual, unassigned);

        return new AutoShiftRunResponse(
                startDate, endDate, dryRun, rawLogs.size(), cleanCount,
                items.size(), inserted, updated, skippedManual, unassigned,
                shiftCounts, items
        );
    }

    @Transactional
    public long rollbackGeneratedShifts(LocalDate startDate, LocalDate endDate) {
        return shiftScheduleRepository.deleteByShiftDateBetweenAndAssignedBy(startDate, endDate, assignedByTag);
    }

    private List<SessionState> runStateMachine(String userId, List<LocalDateTime> punches, List<ShiftTemplate> templates) {
        List<SessionState> sessions = new ArrayList<>();
        SessionState open = null;

        for (LocalDateTime ts : punches) {
            if (open != null) {
                double elapsedHours = Duration.between(open.inTime, ts).toMinutes() / 60.0;
                if (!"UNASSIGNED".equals(open.dbShiftCode) && elapsedHours <= open.maxHours) {
                    open.outTime = ts;
                    open.status = "CLOSED";
                    continue;
                } else {
                    if (open.outTime == null) {
                        open.status = "UNASSIGNED".equals(open.dbShiftCode) ? "MISSED_IN_OR_OUT" : "MISSED_OUT";
                    }
                    sessions.add(open);
                    open = null;
                }
            }

            MatchResult match = matchBestShift(ts.toLocalTime(), templates);
            open = new SessionState();
            open.userId = userId;
            open.inTime = ts;

            if (match != null) {
                open.workDate = ts.minusMinutes(match.diffMins()).toLocalDate();
                open.dbShiftCode = match.template().dbShiftCode();
                open.maxHours = match.template().maxHours();
                open.status = "OPEN";
            } else {
                open.workDate = ts.toLocalDate();
                open.dbShiftCode = "UNASSIGNED";
                open.maxHours = 0;
                open.status = "MISSED_IN_OR_OUT";
            }
        }

        if (open != null) {
            if (open.outTime == null) {
                open.status = "UNASSIGNED".equals(open.dbShiftCode) ? "MISSED_IN_OR_OUT" : "MISSED_OUT";
            }
            sessions.add(open);
        }
        return sessions;
    }

    private String normalizeUserId(String rawId, Set<String> allIds) {
        if (!rawId.startsWith("SE") && allIds.contains("SE" + rawId)) {
            return "SE" + rawId;
        }
        return rawId;
    }

    private record MatchResult(ShiftTemplate template, int diffMins) {}

    private MatchResult matchBestShift(LocalTime punchTime, List<ShiftTemplate> templates) {
        return templates.stream()
                .map(t -> new MatchResult(t, signedMinutesDiff(punchTime, t.start())))
                .filter(m -> m.diffMins() >= -m.template().preMins() && m.diffMins() <= m.template().postMins())
                .min(Comparator
                        .comparingInt((MatchResult m) -> Math.abs(m.diffMins()))
                        .thenComparingInt(m -> m.diffMins() <= 0 ? 0 : 1))
                .orElse(null);
    }

    private int signedMinutesDiff(LocalTime punch, LocalTime shiftStart) {
        int diff = (int) Duration.between(shiftStart, punch).toMinutes();
        if (diff > 720) diff -= 1440;
        if (diff < -720) diff += 1440;
        return diff;
    }
}
