package com.accusharp.autoshift.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "device_logs")
@Getter
@Setter
@NoArgsConstructor
public class DeviceLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_log_id", nullable = false)
    private Long deviceLogId;

    @Column(name = "device_id")
    private Long deviceId;

    @Column(name = "log_date", nullable = false)
    private LocalDateTime logDate;

    @Column(name = "user_id", nullable = false, length = 50)
    private String userId;
}
