package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.test.api.score.stream.ConstraintVerifier;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.solver.domain.*;
import org.junit.jupiter.api.Test;

import java.util.Set;

class TeacherUnavailableConstraintTest {

    private final ConstraintVerifier<TimetableConstraintProvider, TimetableSolution> constraintVerifier =
            ConstraintVerifier.build(new TimetableConstraintProvider(), TimetableSolution.class, LessonOccurrence.class);

    @Test
    void whenTeacherScheduledInUnavailableSlot_penalizesHard() {
        SolverTeacher teacher = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverTimeSlot unavailableSlot = SolverTimeSlot.builder().id(10L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverRoom room = SolverRoom.builder().id(1L).name("R1").build();

        SolverTeacherAvailability unavailable = SolverTeacherAvailability.builder()
                .teacherId(1L).timeSlotId(10L).kind(AvailabilityKind.UNAVAILABLE).build();

        LessonOccurrence occ = LessonOccurrence.builder()
                .id(1L).lessonId(100L).teacher(teacher).subject(math).classGroupIds(Set.of(1L)).timeSlot(unavailableSlot).room(room).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherUnavailable)
                .given(occ, unavailable)
                .penalizesBy(1);
    }

    @Test
    void whenTeacherScheduledInPreferredOrUnrestrictedSlot_noPenalty() {
        SolverTeacher teacher = SolverTeacher.builder().id(1L).fullName("Kamal").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverTimeSlot preferredSlot = SolverTimeSlot.builder().id(10L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverRoom room = SolverRoom.builder().id(1L).name("R1").build();

        SolverTeacherAvailability preferred = SolverTeacherAvailability.builder()
                .teacherId(1L).timeSlotId(10L).kind(AvailabilityKind.PREFERRED).build();
        SolverTeacherAvailability unavailableElsewhere = SolverTeacherAvailability.builder()
                .teacherId(1L).timeSlotId(11L).kind(AvailabilityKind.UNAVAILABLE).build();

        LessonOccurrence occ = LessonOccurrence.builder()
                .id(1L).lessonId(100L).teacher(teacher).subject(math).classGroupIds(Set.of(1L)).timeSlot(preferredSlot).room(room).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::teacherUnavailable)
                .given(occ, preferred, unavailableElsewhere)
                .hasNoImpact();
    }
}
