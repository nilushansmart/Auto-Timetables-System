package me.nilushan.timetables_be.solver.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = {"teacherId", "timeSlotId"})
public class SolverTeacherAvailability {
    private Long teacherId;
    private Long timeSlotId;
    private AvailabilityKind kind;
}
