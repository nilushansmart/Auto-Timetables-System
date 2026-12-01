package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.Joiners;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;
import me.nilushan.timetables_be.solver.domain.SolverTeacherAvailability;

/**
 * Soft constraint (FR-5.15): Reward placing lessons in slots marked PREFERRED by the teacher.
 */
public class TeacherPreferredSlotConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEach(LessonOccurrence.class)
                .join(SolverTeacherAvailability.class,
                        Joiners.equal(LessonOccurrence::getTeacherId, SolverTeacherAvailability::getTeacherId),
                        Joiners.equal(LessonOccurrence::getTimeSlotId, SolverTeacherAvailability::getTimeSlotId),
                        Joiners.filtering((occ, avail) -> avail.getKind() == AvailabilityKind.PREFERRED))
                .reward(HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_TEACHER_PREFERRED_SLOT_WEIGHT))
                .asConstraint(ConstraintCodes.TEACHER_PREFERRED_SLOT);
    }
}
