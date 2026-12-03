package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintCollectors;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Hard constraint (FR-4.2): All lessons belonging to the same parallel group
 * (lesson_group or grade-level O/L subject_basket) must run in the exact same time slots.
 */
public class ParallelGroupSyncConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEach(LessonOccurrence.class)
                .filter(occ -> occ.getParallelGroupKey() != null
                        && occ.getParallelGroupLessonCount() > 1
                        && occ.getTimeSlot() != null)
                .groupBy(LessonOccurrence::getParallelGroupKey,
                        LessonOccurrence::getTimeSlot,
                        LessonOccurrence::getParallelGroupLessonCount,
                        ConstraintCollectors.countDistinct(LessonOccurrence::getLessonId))
                .filter((groupKey, slot, expectedLessons, presentLessons) -> presentLessons < expectedLessons)
                .penalize(HardSoftScore.ONE_HARD,
                        (groupKey, slot, expectedLessons, presentLessons) -> expectedLessons - presentLessons)
                .asConstraint(ConstraintCodes.PARALLEL_GROUP_SYNC);
    }
}
