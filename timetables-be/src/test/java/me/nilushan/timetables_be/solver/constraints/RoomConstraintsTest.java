package me.nilushan.timetables_be.solver.constraints;

import ai.timefold.solver.test.api.score.stream.ConstraintVerifier;
import me.nilushan.timetables_be.model.enums.RoomType;
import me.nilushan.timetables_be.solver.domain.*;
import org.junit.jupiter.api.Test;

import java.util.Set;

class RoomConstraintsTest {

    private final ConstraintVerifier<TimetableConstraintProvider, TimetableSolution> constraintVerifier =
            ConstraintVerifier.build(new TimetableConstraintProvider(), TimetableSolution.class, LessonOccurrence.class);

    @Test
    void roomConflict_whenTwoLessonsShareSameRoomAndSlot_penalizesHard() {
        SolverRoom room = SolverRoom.builder().id(1L).name("Room 101").type(RoomType.CLASSROOM).capacity((short) 40).build();
        SolverTimeSlot slot = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();

        LessonOccurrence o1 = LessonOccurrence.builder().id(1L).lessonId(10L).classGroupIds(Set.of(1L)).timeSlot(slot).room(room).build();
        LessonOccurrence o2 = LessonOccurrence.builder().id(2L).lessonId(11L).classGroupIds(Set.of(2L)).timeSlot(slot).room(room).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::roomConflict)
                .given(o1, o2)
                .penalizesBy(1);
    }

    @Test
    void roomRequirement_whenTypeOrFixedRoomMismatch_penalizesHard() {
        SolverRoom classroom = SolverRoom.builder().id(1L).name("Room 101").type(RoomType.CLASSROOM).capacity((short) 40).build();
        SolverRoom ictLab = SolverRoom.builder().id(2L).name("ICT Lab").type(RoomType.ICT_LAB).capacity((short) 40).build();
        SolverTimeSlot slot = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();

        LessonOccurrence wrongType = LessonOccurrence.builder()
                .id(1L).lessonId(10L).requiredRoomType(RoomType.SCIENCE_LAB).timeSlot(slot).room(classroom).build();
        LessonOccurrence wrongFixed = LessonOccurrence.builder()
                .id(2L).lessonId(11L).fixedRoomId(2L).timeSlot(slot).room(classroom).build();
        LessonOccurrence valid = LessonOccurrence.builder()
                .id(3L).lessonId(12L).requiredRoomType(RoomType.ICT_LAB).fixedRoomId(2L).timeSlot(slot).room(ictLab).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::roomRequirement)
                .given(wrongType, wrongFixed, valid)
                .penalizesBy(2);
    }

    @Test
    void roomCapacity_whenStudentsExceedRoomCapacity_penalizesHard() {
        SolverRoom smallRoom = SolverRoom.builder().id(1L).name("Small Room").type(RoomType.CLASSROOM).capacity((short) 30).build();
        SolverRoom hall = SolverRoom.builder().id(2L).name("Main Hall").type(RoomType.HALL).capacity((short) 100).build();
        SolverTimeSlot slot = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();

        LessonOccurrence tooBig = LessonOccurrence.builder()
                .id(1L).lessonId(10L).requiredCapacity(65).timeSlot(slot).room(smallRoom).build();
        LessonOccurrence fits = LessonOccurrence.builder()
                .id(2L).lessonId(11L).requiredCapacity(65).timeSlot(slot).room(hall).build();

        constraintVerifier.verifyThat(TimetableConstraintProvider::roomCapacity)
                .given(tooBig, fits)
                .penalizesBy(1);
    }
}
