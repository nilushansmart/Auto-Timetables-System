package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Soft constraint (FR-5.12): Avoid scheduling heavy subjects (e.g., Mathematics, Science) in the last period.
 * Weight can be overridden per school via constraint_config (HEAVY_SUBJECT_LAST_PERIOD).
 */
public class HeavySubjectLastPeriodConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEach(LessonOccurrence.class)
                .filter(occ -> occ.getSubject() != null
                        && occ.getSubject().isHeavy()
                        && occ.getTimeSlot() != null
                        && occ.getTimeSlot().isLastPeriodOfDay())
                .penalize(HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_HEAVY_SUBJECT_LAST_PERIOD_WEIGHT))
                .asConstraint(ConstraintCodes.HEAVY_SUBJECT_LAST_PERIOD);
    }
}
