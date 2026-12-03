package me.nilushan.timetables_be.solver.domain;

import ai.timefold.solver.core.api.domain.solution.ConstraintWeightOverrides;
import ai.timefold.solver.core.api.domain.solution.PlanningEntityCollectionProperty;
import ai.timefold.solver.core.api.domain.solution.PlanningScore;
import ai.timefold.solver.core.api.domain.solution.PlanningSolution;
import ai.timefold.solver.core.api.domain.solution.ProblemFactCollectionProperty;
import ai.timefold.solver.core.api.domain.valuerange.ValueRangeProvider;
import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Collections;
import java.util.List;

@PlanningSolution
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TimetableSolution {

    @ProblemFactCollectionProperty
    @Builder.Default
    private List<SolverTeacher> teachers = Collections.emptyList();

    @ProblemFactCollectionProperty
    @Builder.Default
    private List<SolverClassGroup> classGroups = Collections.emptyList();

    @ProblemFactCollectionProperty
    @Builder.Default
    private List<SolverSubject> subjects = Collections.emptyList();

    @ProblemFactCollectionProperty
    @ValueRangeProvider(id = "timeSlotRange")
    @Builder.Default
    private List<SolverTimeSlot> timeSlots = Collections.emptyList();

    @ProblemFactCollectionProperty
    @ValueRangeProvider(id = "roomRange")
    @Builder.Default
    private List<SolverRoom> rooms = Collections.emptyList();

    @ProblemFactCollectionProperty
    @Builder.Default
    private List<SolverTeacherAvailability> teacherAvailabilities = Collections.emptyList();

    @PlanningEntityCollectionProperty
    @Builder.Default
    private List<LessonOccurrence> lessonOccurrences = Collections.emptyList();

    @Builder.Default
    private ConstraintWeightOverrides<HardSoftScore> constraintWeightOverrides = ConstraintWeightOverrides.none();

    @PlanningScore
    private HardSoftScore score;
}
