package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import ai.timefold.solver.core.api.score.stream.Joiners;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

import java.util.Objects;

/**
 * Hard constraint (FR-5.6): Double-period (and multi-period block) occurrences
 * must occupy strictly consecutive TEACHING slots on the same day, never spanning
 * an interval/assembly, and must stay in the same room.
 */
public class DoublePeriodConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEachUniquePair(LessonOccurrence.class,
                        Joiners.equal(LessonOccurrence::getBlockGroupKey),
                        Joiners.filtering((a, b) -> a.getBlockGroupKey() != null
                                && Math.abs(a.getBlockInnerIndex() - b.getBlockInnerIndex()) == 1))
                .filter((a, b) -> computeViolationWeight(a, b) > 0)
                .penalize(HardSoftScore.ONE_HARD, DoublePeriodConstraint::computeViolationWeight)
                .asConstraint(ConstraintCodes.DOUBLE_PERIOD);
    }

    private static int computeViolationWeight(LessonOccurrence a, LessonOccurrence b) {
        if (a.getTimeSlot() == null || b.getTimeSlot() == null) {
            return 0;
        }
        LessonOccurrence first = a.getBlockInnerIndex() < b.getBlockInnerIndex() ? a : b;
        LessonOccurrence second = a.getBlockInnerIndex() < b.getBlockInnerIndex() ? b : a;

        int penalty = 0;
        if (!second.getTimeSlot().isConsecutiveTeachingSlotAfter(first.getTimeSlot())) {
            penalty += 1;
        }
        if (first.getRoom() != null && second.getRoom() != null && !Objects.equals(first.getRoom(), second.getRoom())) {
            penalty += 1;
        }
        return penalty;
    }
}
