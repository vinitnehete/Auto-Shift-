package com.accusharp.autoshift.repository;

import com.accusharp.autoshift.entity.Shift;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ShiftRepository extends JpaRepository<Shift, Long> {
    Optional<Shift> findFirstByShiftCodeIgnoreCaseAndCompanyIdIsNull(String shiftCode);
    Optional<Shift> findFirstByShiftCodeIgnoreCase(String shiftCode);
    List<Shift> findByCompanyIdIsNull();
}
