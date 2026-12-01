package me.nilushan.timetables_be.solver.domain;

import ai.timefold.solver.core.api.domain.entity.PlanningEntity;
import ai.timefold.solver.core.api.domain.lookup.PlanningId;
import ai.timefold.solver.core.api.domain.variable.PlanningVariable;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.nilushan.timetables_be.model.enums.RoomType;

import java.util.Collections;
import java.util.Set;

/**
 * Planning entity representing one required weekly period occurrence of a Lesson.
 * Extension fields (lessonGroupId, blockSize, requiredRoomType, fixedRoomId, pinned)
 * are included cleanly for subsequent solver phases.
 */
@PlanningEntity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class LessonOccurrence {

    @PlanningId
    private Long id;

    private Long lessonId;
    private int occurrenceIndex;

    private SolverTeacher teacher;
    private SolverSubject subject;

    @Builder.Default
    private Set<Long> classGroupIds = Collections.emptySet();

    @Builder.Default
    private short maxPerDay = 2;

    // Extension points for Phase 2 Step 2/3 (groups, double periods, rooms, pinning)
    private Long lessonGroupId;
    @Builder.Default
    private short blockSize = 1;
    private RoomType requiredRoomType;
    private Long fixedRoomId;
    private boolean pinned;

    @PlanningVariable(valueRangeProviderRefs = "timeSlotRange")
    private SolverTimeSlot timeSlot;

    public Short getDayOfWeek() {
        return timeSlot != null ? timeSlot.getDayOfWeek() : null;
    }

    public Long getTeacherId() {
        return teacher != null ? teacher.getId() : null;
    }

    public Long getTimeSlotId() {
        return timeSlot != null ? timeSlot.getId() : null;
    }

    public boolean sharesClassWith(LessonOccurrence other) {
        if (other == null || this.classGroupIds == null || other.classGroupIds == null) {
            return false;
        }
        return !Collections.disjoint(this.classGroupIds, other.classGroupIds);
    }

    public boolean sameLessonGroup(LessonOccurrence other) {
        return other != null
                && this.lessonGroupId != null
                && this.lessonGroupId.equals(other.lessonGroupId);
    }
}
