# Accusharp Auto-Shift Microservice (Standalone)

A separate Spring Boot 4.1.0 / Java 21 microservice that connects to your existing Accusharp HRMS database, reads raw punches from `device_logs`, detects shifts automatically using the 4-shift state machine, and writes shift assignments into `emp_attendance_shift`—**without touching or modifying your main Accusharp backend.**

## Built-In Safety Guardrails
1. **Separate Port (`8095`):** Runs alongside your main HRMS (`8080`) with zero conflicts.
2. **Read-Only Schema (`ddl-auto=none`):** Never alters or migrates any table in your DB.
3. **Dry-Run Default (`dryRun=true`):** Preview all detected shifts in JSON before writing a single row.
4. **Protects Manual Shifts:** Skips any row where `assigned_by != 'AUTO_SHIFT_ENGINE'` unless `overwriteManual=true`.
5. **1-Click Rollback:** All inserted rows are tagged `assigned_by = 'AUTO_SHIFT_ENGINE'` and can be deleted cleanly via `/api/auto-shifts/rollback`.
6. **Cross-Midnight Month Boundary Buffer:** Automatically queries `device_logs` from `startDate - 1 day` to `endDate + 1 day` so night shifts spanning month boundaries close accurately.

## Shift Mapping (Matches Accusharp `DataSeeder.java`)
- `MORNING` (`05:30–08:30` IN band) → `shift.shift_code = MORNING`
- `GENERAL` (`08:30–10:30` IN band) → `shift.shift_code = GENERAL`
- `AFTERNOON` (`10:30–14:00` IN band) → `shift.shift_code = EVENING` *(configurable in `application.properties`)*
- `NIGHT` (`18:35–22:30` IN band) → `shift.shift_code = NIGHT`

## How to Run
1. Update `src/main/resources/application.properties` (or pass `SPRING_DATASOURCE_URL`, `DB_USERNAME`, `DB_PASSWORD`, `DB_DRIVER`).
2. Start the microservice:
   ```bash
   mvn spring-boot:run
   ```
3. **Step 1 — Dry Run (no DB writes):**
   ```bash
   curl -X POST "http://localhost:8095/api/auto-shifts/run?startDate=2026-11-01&endDate=2026-11-30&dryRun=true"
   ```
4. **Step 2 — Write Shifts to `emp_attendance_shift`:**
   ```bash
   curl -X POST "http://localhost:8095/api/auto-shifts/run?startDate=2026-11-01&endDate=2026-11-30&dryRun=false"
   ```
5. **Optional — Rollback Auto-Generated Shifts:**
   ```bash
   curl -X DELETE "http://localhost:8095/api/auto-shifts/rollback?startDate=2026-11-01&endDate=2026-11-30"
   ```
