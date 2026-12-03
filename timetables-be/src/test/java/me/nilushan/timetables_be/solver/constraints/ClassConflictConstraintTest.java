package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.test.api.score.stream.ConstraintVerifier;
import me.nilushan.timetables_be.solver.domain.*;
import org.junit.jupiter.api.Test;

import java.util.Set;

class ClassConflictConstraintTest {

    private final ConstraintVerifier<TimetableConstraintProvider, TimetableSolution> constraintVerifier =
            ConstraintVerifier.build(new TimetableConstraintProvider(), TimetableSolution.class, LessonOccurrence.class);

    @Test
    void whenSameClassAssignedTwoLessonsInSameSlot_penalizesHard() {
        SolverTeacher t1 = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverTeacher t2 = SolverTeacher.builder().id(2L).fullName("Sunil").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverSubject hist = SolverSubject.builder().id(2L).code("HIST").nameEn("History").build();
        SolverTimeSlot slot = SolverTimeSlot.builder().id(10L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverRoom room1 = SolverRoom.builder().id(1L).name("R1").build();
        SolverRoom room2 = SolverRoom.builder().id(2L).name("R2").build();

        LessonOccurrence occ1 = LessonOccurrence.builder()
                .id(1L).lessonId(100L).teacher(t1).subject(math).classGroupIds(Set.of(5L)).timeSlot(slot).room(room1).build();
        LessonOccurrence occ2 = LessonOccurrence.builder()
                .id(2L).lessonId(101L).teacher(t2).subject(hist).classGroupIds(Set.of(5L, 6L)).timeSlot(slot).room(room2).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::classConflict)
                .given(occ1, occ2)
                .penalizesBy(1);
    }

    @Test
    void whenSameClassSharesSlotForDifferentLessonsInSameParallelGroup_noPenalty() {
        SolverTeacher t1 = SolverTeacher.builder().id(1L).fullName("Ven. Thero").build();
        SolverTeacher t2 = SolverTeacher.builder().id(2L).fullName("Rev. Fr.").build();
        SolverSubject buddhism = SolverSubject.builder().id(1L).code("REL_BUD").nameEn("Buddhism").religion(true).build();
        SolverSubject catholic = SolverSubject.builder().id(2L).code("REL_CAT").nameEn("Catholicism").religion(true).build();
        SolverTimeSlot slot = SolverTimeSlot.builder().id(10L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverRoom room1 = SolverRoom.builder().id(1L).name("R1").build();
        SolverRoom room2 = SolverRoom.builder().id(2L).name("R2").build();

        LessonOccurrence occ1 = LessonOccurrence.builder()
                .id(1L).lessonId(100L).teacher(t1).subject(buddhism)
                .classGroupIds(Set.of(5L)).parallelGroupKey("GROUP:1").parallelGroupLessonCount(2)
                .timeSlot(slot).room(room1).build();
        LessonOccurrence occ2 = LessonOccurrence.builder()
                .id(2L).lessonId(101L).teacher(t2).subject(catholic)
                .classGroupIds(Set.of(5L)).parallelGroupKey("GROUP:1").parallelGroupLessonCount(2)
                .timeSlot(slot).room(room2).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::classConflict)
                .given(occ1, occ2)
                .hasNoImpact();
    }

    @Test
    void whenDifferentClassesInSameSlot_orSameClassInDifferentSlots_noPenalty() {
        SolverTeacher t1 = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverTeacher t2 = SolverTeacher.builder().id(2L).fullName("Sunil").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverTimeSlot slot1 = SolverTimeSlot.builder().id(10L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot slot2 = SolverTimeSlot.builder().id(11L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();
        SolverRoom room1 = SolverRoom.builder().id(1L).name("R1").build();
        SolverRoom room2 = SolverRoom.builder().id(2L).name("R2").build();

        LessonOccurrence occ1 = LessonOccurrence.builder()
                .id(1L).lessonId(100L).teacher(t1).subject(math).classGroupIds(Set.of(5L)).timeSlot(slot1).room(room1).build();
        LessonOccurrence occ2 = LessonOccurrence.builder()
                .id(2L).lessonId(101L).teacher(t2).subject(math).classGroupIds(Set.of(6L)).timeSlot(slot1).room(room2).build();
        LessonOccurrence occ3 = LessonOccurrence.builder()
                .id(3L).lessonId(102L).teacher(t2).subject(math).classGroupIds(Set.of(5L)).timeSlot(slot2).room(room1).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::classConflict)
                .given(occ1, occ2, occ3)
                .hasNoImpact();
    }
}
