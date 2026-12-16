package com.accusharp.autoshift.repository;

import com.accusharp.autoshift.entity.ShiftSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ShiftScheduleRepository extends JpaRepository<ShiftSchedule, Long> {
    Optional<ShiftSchedule> findByUserIdAndShiftDate(String userId, LocalDate shiftDate);
    List<ShiftSchedule> findByShiftDateBetweenAndAssignedBy(LocalDate start, LocalDate end, String assignedBy);
    long deleteByShiftDateBetweenAndAssignedBy(LocalDate start, LocalDate end, String assignedBy);
}
