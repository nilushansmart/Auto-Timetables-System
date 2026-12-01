package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.test.api.score.stream.ConstraintVerifier;
import me.nilushan.timetables_be.solver.domain.*;
import org.junit.jupiter.api.Test;

import java.util.Set;

class ParallelGroupSyncConstraintTest {

    private final ConstraintVerifier<TimetableConstraintProvider, TimetableSolution> constraintVerifier =
            ConstraintVerifier.build(new TimetableConstraintProvider(), TimetableSolution.class, LessonOccurrence.class);

    @Test
    void whenParallelLessonsPlacedInDifferentSlots_penalizesHard() {
        SolverTeacher t1 = SolverTeacher.builder().id(1L).fullName("T1").build();
        SolverTeacher t2 = SolverTeacher.builder().id(2L).fullName("T2").build();
        SolverSubject s1 = SolverSubject.builder().id(1L).code("ART").nameEn("Art").build();
        SolverSubject s2 = SolverSubject.builder().id(2L).code("MUS").nameEn("Music").build();
        SolverTimeSlot slot1 = SolverTimeSlot.builder().id(10L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot slot2 = SolverTimeSlot.builder().id(11L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();
        SolverRoom room1 = SolverRoom.builder().id(1L).name("R1").build();
        SolverRoom room2 = SolverRoom.builder().id(2L).name("R2").build();

        LessonOccurrence o1 = LessonOccurrence.builder()
                .id(1L).lessonId(100L).teacher(t1).subject(s1).classGroupIds(Set.of(1L))
                .parallelGroupKey("BASKET:1").parallelGroupLessonCount(2).timeSlot(slot1).room(room1).build();
        LessonOccurrence o2 = LessonOccurrence.builder()
                .id(2L).lessonId(101L).teacher(t2).subject(s2).classGroupIds(Set.of(2L))
                .parallelGroupKey("BASKET:1").parallelGroupLessonCount(2).timeSlot(slot2).room(room2).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::parallelGroupSync)
                .given(o1, o2)
                .penalizesBy(2);
    }

    @Test
    void whenAllParallelLessonsShareSameSlot_noPenalty() {
        SolverTeacher t1 = SolverTeacher.builder().id(1L).fullName("T1").build();
        SolverTeacher t2 = SolverTeacher.builder().id(2L).fullName("T2").build();
        SolverSubject s1 = SolverSubject.builder().id(1L).code("ART").nameEn("Art").build();
        SolverSubject s2 = SolverSubject.builder().id(2L).code("MUS").nameEn("Music").build();
        SolverTimeSlot slot1 = SolverTimeSlot.builder().id(10L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverRoom room1 = SolverRoom.builder().id(1L).name("R1").build();
        SolverRoom room2 = SolverRoom.builder().id(2L).name("R2").build();

        LessonOccurrence o1 = LessonOccurrence.builder()
                .id(1L).lessonId(100L).teacher(t1).subject(s1).classGroupIds(Set.of(1L))
                .parallelGroupKey("BASKET:1").parallelGroupLessonCount(2).timeSlot(slot1).room(room1).build();
        LessonOccurrence o2 = LessonOccurrence.builder()
                .id(2L).lessonId(101L).teacher(t2).subject(s2).classGroupIds(Set.of(2L))
                .parallelGroupKey("BASKET:1").parallelGroupLessonCount(2).timeSlot(slot1).room(room2).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::parallelGroupSync)
                .given(o1, o2)
                .hasNoImpact();
    }
}
