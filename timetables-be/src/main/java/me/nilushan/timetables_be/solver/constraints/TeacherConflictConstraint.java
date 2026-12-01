package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.Joiners;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Hard constraint (FR-5.1): A teacher teaches at most one lesson occurrence per time slot.
 */
public class TeacherConflictConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEachUniquePair(LessonOccurrence.class,
                        Joiners.equal(LessonOccurrence::getTimeSlot),
                        Joiners.equal(LessonOccurrence::getTeacher))
                .penalize(HardSoftScore.ONE_HARD)
                .asConstraint(ConstraintCodes.TEACHER_CONFLICT);
    }
}
