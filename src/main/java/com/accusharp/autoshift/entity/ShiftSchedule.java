package com.accusharp.autoshift.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(
    name = "emp_attendance_shift",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_shift_schedule_user_date",
        columnNames = {"user_id", "shift_date"}
    )
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShiftSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, length = 50)
    private String userId;

    @Column(name = "shift_date", nullable = false)
    private LocalDate shiftDate;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "shift_id", nullable = false)
    private Shift shift;

    @Column(name = "week_off", nullable = false)
    private boolean weekOff;

    @Column(name = "assigned_by", length = 50)
    private String assignedBy;
}
