package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.Joiners;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;
import me.nilushan.timetables_be.solver.domain.SolverTeacherAvailability;

/**
 * Hard constraint (FR-5.5): No lesson is placed in a slot where its teacher is marked UNAVAILABLE.
 */
public class TeacherUnavailableConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEach(LessonOccurrence.class)
                .join(SolverTeacherAvailability.class,
                        Joiners.equal(LessonOccurrence::getTeacherId, SolverTeacherAvailability::getTeacherId),
                        Joiners.equal(LessonOccurrence::getTimeSlotId, SolverTeacherAvailability::getTimeSlotId),
                        Joiners.filtering((occ, avail) -> avail.getKind() == AvailabilityKind.UNAVAILABLE))
                .penalize(HardSoftScore.ONE_HARD)
                .asConstraint(ConstraintCodes.TEACHER_UNAVAILABLE);
    }
}
