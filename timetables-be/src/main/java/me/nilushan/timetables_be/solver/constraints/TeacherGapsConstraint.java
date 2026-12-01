package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintCollectors;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Soft constraint (FR-5.13): Minimise free teaching gaps between a teacher's first and last period of a day.
 * Uses contiguous teachingPeriodIndexOnDay so breaks/intervals do not count as gaps.
 */
public class TeacherGapsConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEach(LessonOccurrence.class)
                .filter(occ -> occ.getTeacher() != null && occ.getTimeSlot() != null)
                .groupBy(LessonOccurrence::getTeacher,
                        LessonOccurrence::getDayOfWeek,
                        ConstraintCollectors.toSortedSet(occ -> occ.getTimeSlot().getTeachingPeriodIndexOnDay()))
                .filter((teacher, day, indices) -> indices.size() > 1
                        && (indices.last() - indices.first() + 1 - indices.size()) > 0)
                .penalize(HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_TEACHER_MINIMIZE_GAPS_WEIGHT),
                        (teacher, day, indices) -> indices.last() - indices.first() + 1 - indices.size())
                .asConstraint(ConstraintCodes.TEACHER_MINIMIZE_GAPS);
    }
}
