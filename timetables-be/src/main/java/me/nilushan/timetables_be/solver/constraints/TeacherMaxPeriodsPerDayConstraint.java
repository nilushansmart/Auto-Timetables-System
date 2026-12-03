package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintCollectors;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Hard constraint (FR-5.9): Teacher daily period limit (max_periods_day) must be respected.
 */
public class TeacherMaxPeriodsPerDayConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEach(LessonOccurrence.class)
                .filter(occ -> occ.getTeacher() != null
                        && occ.getTeacher().getMaxPeriodsDay() != null
                        && occ.getDayOfWeek() != null)
                .groupBy(LessonOccurrence::getTeacher,
                        LessonOccurrence::getDayOfWeek,
                        ConstraintCollectors.count())
                .filter((teacher, day, count) -> count > teacher.getMaxPeriodsDay())
                .penalize(HardSoftScore.ONE_HARD,
                        (teacher, day, count) -> count - teacher.getMaxPeriodsDay())
                .asConstraint(ConstraintCodes.TEACHER_MAX_PERIODS_DAY);
    }
}
