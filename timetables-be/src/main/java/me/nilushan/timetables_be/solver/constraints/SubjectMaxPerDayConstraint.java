package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintCollectors;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Soft constraint (FR-5.11): Spread each lesson across days; penalize periods exceeding max_per_day.
 * Weight can be overridden per school via constraint_config (SUBJECT_MAX_PER_DAY).
 */
public class SubjectMaxPerDayConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEach(LessonOccurrence.class)
                .filter(occ -> occ.getLessonId() != null && occ.getDayOfWeek() != null)
                .groupBy(LessonOccurrence::getLessonId,
                        LessonOccurrence::getDayOfWeek,
                        LessonOccurrence::getMaxPerDay,
                        ConstraintCollectors.count())
                .filter((lessonId, day, maxPerDay, count) -> count > maxPerDay)
                .penalize(HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_SUBJECT_MAX_PER_DAY_WEIGHT),
                        (lessonId, day, maxPerDay, count) -> count - maxPerDay)
                .asConstraint(ConstraintCodes.SUBJECT_MAX_PER_DAY);
    }
}
