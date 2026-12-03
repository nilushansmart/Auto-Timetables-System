package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintCollectors;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Soft constraint (FR-5.14): Balance teacher workload across days using convex daily pair penalty c*(c-1)/2,
 * which strictly prefers spreading periods evenly across all available days.
 */
public class TeacherLoadBalanceConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEach(LessonOccurrence.class)
                .filter(occ -> occ.getTeacher() != null && occ.getDayOfWeek() != null)
                .groupBy(LessonOccurrence::getTeacher,
                        LessonOccurrence::getDayOfWeek,
                        ConstraintCollectors.count())
                .filter((teacher, day, count) -> count > 1)
                .penalize(HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_TEACHER_BALANCE_LOAD_WEIGHT),
                        (teacher, day, count) -> (count * (count - 1)) / 2)
                .asConstraint(ConstraintCodes.TEACHER_BALANCE_LOAD);
    }
}
