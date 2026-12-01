package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.test.api.score.stream.ConstraintVerifier;
import me.nilushan.timetables_be.solver.domain.*;
import org.junit.jupiter.api.Test;

import java.util.Set;

class TeacherConflictConstraintTest {

    private final ConstraintVerifier<TimetableConstraintProvider, TimetableSolution> constraintVerifier =
            ConstraintVerifier.build(new TimetableConstraintProvider(), TimetableSolution.class, LessonOccurrence.class);

    @Test
    void whenSameTeacherAssignedTwoLessonsInSameSlot_penalizesHard() {
        SolverTeacher teacher = SolverTeacher.builder().id(1L).fullName("Kamal Perera").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverTimeSlot slot = SolverTimeSlot.builder().id(10L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverRoom room = SolverRoom.builder().id(1L).name("R1").build();

        LessonOccurrence occ1 = LessonOccurrence.builder()
                .id(1L).lessonId(100L).teacher(teacher).subject(math).classGroupIds(Set.of(1L)).timeSlot(slot).room(room).build();
        LessonOccurrence occ2 = LessonOccurrence.builder()
                .id(2L).lessonId(101L).teacher(teacher).subject(math).classGroupIds(Set.of(2L)).timeSlot(slot).room(room).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherConflict)
                .given(occ1, occ2)
                .penalizesBy(1);
    }

    @Test
    void whenSameTeacherInDifferentSlots_orDifferentTeachersInSameSlot_noPenalty() {
        SolverTeacher t1 = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverTeacher t2 = SolverTeacher.builder().id(2L).fullName("Nimal").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverTimeSlot slot1 = SolverTimeSlot.builder().id(10L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot slot2 = SolverTimeSlot.builder().id(11L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();
        SolverRoom room = SolverRoom.builder().id(1L).name("R1").build();

        LessonOccurrence occ1 = LessonOccurrence.builder()
                .id(1L).lessonId(100L).teacher(t1).subject(math).classGroupIds(Set.of(1L)).timeSlot(slot1).room(room).build();
        LessonOccurrence occ2 = LessonOccurrence.builder()
                .id(2L).lessonId(101L).teacher(t1).subject(math).classGroupIds(Set.of(2L)).timeSlot(slot2).room(room).build();
        LessonOccurrence occ3 = LessonOccurrence.builder()
                .id(3L).lessonId(102L).teacher(t2).subject(math).classGroupIds(Set.of(3L)).timeSlot(slot1).room(room).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherConflict)
                .given(occ1, occ2, occ3)
                .hasNoImpact();
    }
}
