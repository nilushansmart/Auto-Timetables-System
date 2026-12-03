package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Soft constraint (FR-5.16): Prefer scheduling each class's class teacher in the first period of the day.
 */
public class ClassTeacherFirstPeriodConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEach(LessonOccurrence.class)
                .filter(occ -> occ.isTaughtByClassTeacher()
                        && occ.getTimeSlot() != null
                        && occ.getTimeSlot().isFirstPeriodOfDay())
                .reward(HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_CLASS_TEACHER_FIRST_PERIOD_WEIGHT))
                .asConstraint(ConstraintCodes.CLASS_TEACHER_FIRST_PERIOD);
    }
}
