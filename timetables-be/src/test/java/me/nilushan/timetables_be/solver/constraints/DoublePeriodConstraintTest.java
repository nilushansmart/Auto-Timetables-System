package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.test.api.score.stream.ConstraintVerifier;
import me.nilushan.timetables_be.model.enums.RoomType;
import me.nilushan.timetables_be.solver.domain.*;
import org.junit.jupiter.api.Test;

import java.util.Set;

class DoublePeriodConstraintTest {

    private final ConstraintVerifier<TimetableConstraintProvider, TimetableSolution> constraintVerifier =
            ConstraintVerifier.build(new TimetableConstraintProvider(), TimetableSolution.class, LessonOccurrence.class);

    @Test
    void whenDoublePeriodConsecutiveInSameRoom_noPenalty() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("T1").build();
        SolverSubject sci = SolverSubject.builder().id(1L).code("SCI").nameEn("Science").build();
        SolverRoom lab = SolverRoom.builder().id(1L).name("Lab 1").type(RoomType.SCIENCE_LAB).build();

        SolverTimeSlot p1 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot p2 = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();

        LessonOccurrence o1 = LessonOccurrence.builder()
                .id(1L).lessonId(10L).blockSize((short) 2).blockGroupKey("10:0").blockInnerIndex(0)
                .teacher(t).subject(sci).classGroupIds(Set.of(1L)).timeSlot(p1).room(lab).build();
        LessonOccurrence o2 = LessonOccurrence.builder()
                .id(2L).lessonId(10L).blockSize((short) 2).blockGroupKey("10:0").blockInnerIndex(1)
                .teacher(t).subject(sci).classGroupIds(Set.of(1L)).timeSlot(p2).room(lab).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::doublePeriod)
                .given(o1, o2)
                .hasNoImpact();
    }

    @Test
    void whenDoublePeriodSpansInterval_penalizesHard() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("T1").build();
        SolverSubject sci = SolverSubject.builder().id(1L).code("SCI").nameEn("Science").build();
        SolverRoom lab = SolverRoom.builder().id(1L).name("Lab 1").type(RoomType.SCIENCE_LAB).build();

        // Period 4 (idx 3) and Period 6 (idx 4) with Period 5 = INTERVAL in between => periodNo not adjacent!
        SolverTimeSlot p4 = SolverTimeSlot.builder().id(4L).dayOfWeek((short) 1).periodNo((short) 4).teachingPeriodIndexOnDay(3).build();
        SolverTimeSlot p6 = SolverTimeSlot.builder().id(6L).dayOfWeek((short) 1).periodNo((short) 6).teachingPeriodIndexOnDay(4).build();

        LessonOccurrence o1 = LessonOccurrence.builder()
                .id(1L).lessonId(10L).blockSize((short) 2).blockGroupKey("10:0").blockInnerIndex(0)
                .teacher(t).subject(sci).classGroupIds(Set.of(1L)).timeSlot(p4).room(lab).build();
        LessonOccurrence o2 = LessonOccurrence.builder()
                .id(2L).lessonId(10L).blockSize((short) 2).blockGroupKey("10:0").blockInnerIndex(1)
                .teacher(t).subject(sci).classGroupIds(Set.of(1L)).timeSlot(p6).room(lab).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::doublePeriod)
                .given(o1, o2)
                .penalizesBy(1);
    }

    @Test
    void whenDoublePeriodChangesRoomMidBlock_penalizesHard() {
        SolverTeacher t = SolverTeacher.builder().id(1L).fullName("T1").build();
        SolverSubject sci = SolverSubject.builder().id(1L).code("SCI").nameEn("Science").build();
        SolverRoom lab1 = SolverRoom.builder().id(1L).name("Lab 1").type(RoomType.SCIENCE_LAB).build();
        SolverRoom lab2 = SolverRoom.builder().id(2L).name("Lab 2").type(RoomType.SCIENCE_LAB).build();

        SolverTimeSlot p1 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot p2 = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();

        LessonOccurrence o1 = LessonOccurrence.builder()
                .id(1L).lessonId(10L).blockSize((short) 2).blockGroupKey("10:0").blockInnerIndex(0)
                .teacher(t).subject(sci).classGroupIds(Set.of(1L)).timeSlot(p1).room(lab1).build();
        LessonOccurrence o2 = LessonOccurrence.builder()
                .id(2L).lessonId(10L).blockSize((short) 2).blockGroupKey("10:0").blockInnerIndex(1)
                .teacher(t).subject(sci).classGroupIds(Set.of(1L)).timeSlot(p2).room(lab2).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::doublePeriod)
                .given(o1, o2)
                .penalizesBy(1);
    }
}
