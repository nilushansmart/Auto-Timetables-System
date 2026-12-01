package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.stream.Constraint;
import ai.timefold.solver.core.api.score.stream.ConstraintFactory;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;

/**
 * Hard constraint (FR-5.8): Required room type (e.g., SCIENCE_LAB, ICT_LAB)
 * and fixed room assignments must be respected.
 */
public class RoomRequirementConstraint {

    public Constraint build(ConstraintFactory constraintFactory) {
        return constraintFactory
                .forEachIncludingUnassigned(LessonOccurrence.class)
                .filter(occ -> occ.getRoom() != null && (
                        (occ.getFixedRoomId() != null && !occ.getFixedRoomId().equals(occ.getRoomId()))
                                || (occ.getRequiredRoomType() != null && occ.getRoom().getType() != occ.getRequiredRoomType())
                ))
                .penalize(HardSoftScore.ONE_HARD)
                .asConstraint(ConstraintCodes.ROOM_REQUIREMENT);
    }
}
