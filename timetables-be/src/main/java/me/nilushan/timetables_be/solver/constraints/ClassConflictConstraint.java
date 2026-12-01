package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.Joiners;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Hard constraint (FR-5.2): A class attends at most one lesson per time slot,
 * except different lessons belonging to the same parallel group (religion split,
 * O/L basket, A/L stream elective).
 */
public class ClassConflictConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEachUniquePair(LessonOccurrence.class,
                        Joiners.equal(LessonOccurrence::getTimeSlot),
                        Joiners.filtering((a, b) -> a.sharesClassWith(b) && !a.sameParallelGroupWithDifferentLesson(b)))
                .penalize(HardSoftScore.ONE_HARD)
                .asConstraint(ConstraintCodes.CLASS_CONFLICT);
    }
}
