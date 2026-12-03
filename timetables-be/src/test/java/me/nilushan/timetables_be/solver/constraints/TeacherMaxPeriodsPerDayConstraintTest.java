package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.test.api.score.stream.ConstraintVerifier;
import me.nilushan.timetables_be.solver.domain.*;
import org.junit.jupiter.api.Test;

import java.util.Set;

class TeacherMaxPeriodsPerDayConstraintTest {

    private final ConstraintVerifier<TimetableConstraintProvider, TimetableSolution> constraintVerifier =
            ConstraintVerifier.build(new TimetableConstraintProvider(), TimetableSolution.class, LessonOccurrence.class);

    @Test
    void whenTeacherExceedsMaxPeriodsPerDay_penalizesByExcessCount() {
        SolverTeacher teacher = SolverTeacher.builder().id(1L).fullName("Kamal").maxPeriodsDay((short) 2).build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverRoom room = SolverRoom.builder().id(1L).name("R1").build();

        SolverTimeSlot d1p1 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot d1p2 = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();
        SolverTimeSlot d1p3 = SolverTimeSlot.builder().id(3L).dayOfWeek((short) 1).periodNo((short) 3).teachingPeriodIndexOnDay(2).build();
        SolverTimeSlot d1p4 = SolverTimeSlot.builder().id(4L).dayOfWeek((short) 1).periodNo((short) 4).teachingPeriodIndexOnDay(3).build();

        LessonOccurrence o1 = LessonOccurrence.builder().id(1L).lessonId(1L).teacher(teacher).subject(math).classGroupIds(Set.of(1L)).timeSlot(d1p1).room(room).build();
        LessonOccurrence o2 = LessonOccurrence.builder().id(2L).lessonId(2L).teacher(teacher).subject(math).classGroupIds(Set.of(2L)).timeSlot(d1p2).room(room).build();
        LessonOccurrence o3 = LessonOccurrence.builder().id(3L).lessonId(3L).teacher(teacher).subject(math).classGroupIds(Set.of(3L)).timeSlot(d1p3).room(room).build();
        LessonOccurrence o4 = LessonOccurrence.builder().id(4L).lessonId(4L).teacher(teacher).subject(math).classGroupIds(Set.of(4L)).timeSlot(d1p4).room(room).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherMaxPeriodsPerDay)
                .given(o1, o2, o3, o4)
                .penalizesBy(2);
    }

    @Test
    void whenTeacherWithinDailyLimit_noPenalty() {
        SolverTeacher teacher = SolverTeacher.builder().id(1L).fullName("Kamal").maxPeriodsDay((short) 2).build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverRoom room = SolverRoom.builder().id(1L).name("R1").build();

        SolverTimeSlot d1p1 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot d1p2 = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 1).periodNo((short) 2).teachingPeriodIndexOnDay(1).build();
        SolverTimeSlot d2p1 = SolverTimeSlot.builder().id(3L).dayOfWeek((short) 2).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();

        LessonOccurrence o1 = LessonOccurrence.builder().id(1L).lessonId(1L).teacher(teacher).subject(math).classGroupIds(Set.of(1L)).timeSlot(d1p1).room(room).build();
        LessonOccurrence o2 = LessonOccurrence.builder().id(2L).lessonId(2L).teacher(teacher).subject(math).classGroupIds(Set.of(2L)).timeSlot(d1p2).room(room).build();
        LessonOccurrence o3 = LessonOccurrence.builder().id(3L).lessonId(3L).teacher(teacher).subject(math).classGroupIds(Set.of(3L)).timeSlot(d2p1).room(room).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherMaxPeriodsPerDay)
                .given(o1, o2, o3)
                .hasNoImpact();
    }
}
