package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.Joiners;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Soft constraint: Avoid scheduling the same lesson/subject twice on the same day,
 * unless the occurrences form a consecutive double-period block.
 */
public class AvoidSameSubjectTwicePerDayConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEachUniquePair(LessonOccurrence.class,
                        Joiners.equal(LessonOccurrence::getLessonId),
                        Joiners.equal(LessonOccurrence::getDayOfWeek))
                .filter((a, b) -> a.getLessonId() != null
                        && a.getDayOfWeek() != null
                        && !a.sameBlockGroup(b))
                .penalize(HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_AVOID_SAME_SUBJECT_TWICE_DAY_WEIGHT))
                .asConstraint(ConstraintCodes.AVOID_SAME_SUBJECT_TWICE_DAY);
    }
}
