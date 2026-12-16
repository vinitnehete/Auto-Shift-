package com.accusharp.autoshift.repository;

import com.accusharp.autoshift.entity.DeviceLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface DeviceLogRepository extends JpaRepository<DeviceLog, Long> {
    List<DeviceLog> findByLogDateBetweenOrderByUserIdAscLogDateAscDeviceLogIdAsc(
            LocalDateTime start, LocalDateTime end);
}
