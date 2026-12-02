package me.nilushan.timetables_be.solver.domain;

import ai.timefold.solver.core.api.domain.entity.PlanningEntity;
import ai.timefold.solver.core.api.domain.entity.PlanningPin;
import ai.timefold.solver.core.api.domain.lookup.PlanningId;
import ai.timefold.solver.core.api.domain.valuerange.ValueRangeProvider;
import ai.timefold.solver.core.api.domain.variable.PlanningVariable;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.nilushan.timetables_be.model.enums.RoomType;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Planning entity representing one required weekly period occurrence of a Lesson.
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

    // Parallel groups: derived from lesson_group OR O/L subject_basket
    private Long lessonGroupId;
    private String parallelGroupKey;
    private int parallelGroupLessonCount;

    // Double/multi-period blocks (blockSize >= 2)
    @Builder.Default
    private short blockSize = 1;
    private String blockGroupKey;
    private int blockInnerIndex;

    // Room requirements & capacity
    private RoomType requiredRoomType;
    private Long fixedRoomId;
    private int requiredCapacity;

    // True when teacher is the class teacher of at least one linked classGroup
    private boolean taughtByClassTeacher;

    @Builder.Default
    private List<SolverTimeSlot> eligibleTimeSlots = Collections.emptyList();

    @Builder.Default
    private List<SolverRoom> eligibleRooms = Collections.emptyList();

    @ValueRangeProvider(id = "eligibleTimeSlotRange")
    public List<SolverTimeSlot> getEligibleTimeSlotRange() {
        if ((eligibleTimeSlots == null || eligibleTimeSlots.isEmpty()) && timeSlot != null) {
            return List.of(timeSlot);
        }
        return eligibleTimeSlots;
    }

    @ValueRangeProvider(id = "eligibleRoomRange")
    public List<SolverRoom> getEligibleRoomRange() {
        if ((eligibleRooms == null || eligibleRooms.isEmpty()) && room != null) {
            return List.of(room);
        }
        return eligibleRooms;
    }

    @PlanningPin
    private boolean pinned;

    @PlanningVariable(valueRangeProviderRefs = "eligibleTimeSlotRange")
    private SolverTimeSlot timeSlot;

    @PlanningVariable(valueRangeProviderRefs = "eligibleRoomRange")
    private SolverRoom room;

    public Short getDayOfWeek() {
        return timeSlot != null ? timeSlot.getDayOfWeek() : null;
    }

    public Long getTeacherId() {
        return teacher != null ? teacher.getId() : null;
    }

    public Long getTimeSlotId() {
        return timeSlot != null ? timeSlot.getId() : null;
    }

    public Long getRoomId() {
        return room != null ? room.getId() : null;
    }

    public boolean sharesClassWith(LessonOccurrence other) {
        if (other == null || this.classGroupIds == null || other.classGroupIds == null) {
            return false;
        }
        return !Collections.disjoint(this.classGroupIds, other.classGroupIds);
    }

    /**
     * Different lessons inside the same parallel group (religion splits, O/L baskets,
     * A/L electives, combined groups) are allowed to share a slot for the same class.
     */
    public boolean sameParallelGroupWithDifferentLesson(LessonOccurrence other) {
        return other != null
                && this.parallelGroupKey != null
                && this.parallelGroupKey.equals(other.parallelGroupKey)
                && !Objects.equals(this.lessonId, other.lessonId);
    }

    public boolean sameBlockGroup(LessonOccurrence other) {
        return other != null
                && this.blockGroupKey != null
                && this.blockGroupKey.equals(other.blockGroupKey);
    }
}
