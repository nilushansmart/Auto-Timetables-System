package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Hard constraint (FR-5.8): Room capacity must accommodate the lesson's student count.
 */
public class RoomCapacityConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEachIncludingUnassigned(LessonOccurrence.class)
                .filter(occ -> occ.getRoom() != null
                        && occ.getRequiredCapacity() > 0
                        && occ.getRoom().getCapacity() != null
                        && occ.getRoom().getCapacity() < occ.getRequiredCapacity())
                .penalize(HardSoftScore.ONE_HARD)
                .asConstraint(ConstraintCodes.ROOM_CAPACITY);
    }
}
