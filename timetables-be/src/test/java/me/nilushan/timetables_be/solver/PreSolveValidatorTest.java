package me.nilushan.timetables_be.solver;

import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.model.enums.RoomType;
import me.nilushan.timetables_be.model.enums.SlotType;
import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;
import me.nilushan.timetables_be.solver.dto.PreSolveIssue;
import me.nilushan.timetables_be.solver.service.impl.PreSolveValidatorImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class PreSolveValidatorTest {

    private PreSolveValidatorImpl validator;
    private List<TimeSlot> teachingSlots;
    private List<Room> rooms;
    private Map<Long, Teacher> teacherMap;
    private Map<Long, ClassGroup> classGroupMap;
    private Map<Long, Subject> subjectMap;

    @BeforeEach
    void setUp() {
        validator = new PreSolveValidatorImpl();
        teachingSlots = new ArrayList<>();
        long slotId = 1L;
        for (short d = 1; d <= 5; d++) {
            for (short p = 1; p <= 4; p++) {
                teachingSlots.add(TimeSlot.builder()
                        .id(slotId++)
                        .schoolId(1L)
                        .dayOfWeek(d)
                        .periodNo(p)
                        .startTime(LocalTime.of(8 + p - 1, 0))
                        .endTime(LocalTime.of(8 + p - 1, 40))
                        .slotType(SlotType.TEACHING)
                        .build());
            }
        }
        rooms = List.of(
                Room.builder().id(1L).schoolId(1L).name("Room 101").type(RoomType.CLASSROOM).capacity((short) 45).build(),
                Room.builder().id(2L).schoolId(1L).name("Room 102").type(RoomType.CLASSROOM).capacity((short) 45).build()
        );
        teacherMap = Map.of(
                1L, Teacher.builder().id(1L).fullName("Kamal Perera").maxPeriodsWeek((short) 18).maxPeriodsDay((short) 4).active(true).build(),
                2L, Teacher.builder().id(2L).fullName("Nimal Silva").maxPeriodsWeek((short) 18).maxPeriodsDay((short) 4).active(true).build()
        );
        classGroupMap = Map.of(1L, ClassGroup.builder().id(1L).name("7-A").studentCount((short) 35).build());
        subjectMap = Map.of(
                1L, Subject.builder().id(1L).code("MATH").nameEn("Mathematics").build(),
                2L, Subject.builder().id(2L).code("SCI").nameEn("Science").build()
        );
    }

    @Test
    void validDataset_passesWithNoErrors() {
        Lesson lesson = Lesson.builder().id(10L).teacherId(1L).subjectId(1L).periodsPerWeek((short) 5).maxPerDay((short) 1).build();
        PreSolveCheckResult result = validator.validate(
                teachingSlots, rooms, List.of(lesson), Map.of(10L, Set.of(1L)),
                Map.of(10L, 35), Map.of(), teacherMap, classGroupMap, subjectMap, List.of()
        );
        assertThat(result.valid()).isTrue();
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void teacherAssignedMoreThanAvailableSlots_failsWithReadableMessage() {
        List<TeacherAvailability> unavail = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            unavail.add(TeacherAvailability.builder()
                    .id(new TeacherAvailabilityId(1L, teachingSlots.get(i).getId()))
                    .kind(AvailabilityKind.UNAVAILABLE)
                    .build());
        }
        Lesson lesson = Lesson.builder().id(10L).teacherId(1L).subjectId(1L).periodsPerWeek((short) 6).maxPerDay((short) 2).build();

        PreSolveCheckResult result = validator.validate(
                teachingSlots, rooms, List.of(lesson), Map.of(10L, Set.of(1L)),
                Map.of(10L, 35), Map.of(), teacherMap, classGroupMap, subjectMap, unavail
        );
        assertThat(result.valid()).isFalse();
        assertThat(result.errors())
                .extracting(PreSolveIssue::code)
                .contains("TEACHER_SLOT_SHORTAGE");
        assertThat(result.errors().get(0).message()).contains("Kamal Perera");
    }

    @Test
    void classAssignedMoreThanTotalSlots_failsWithReadableMessage() {
        Lesson lesson = Lesson.builder().id(10L).teacherId(1L).subjectId(1L).periodsPerWeek((short) 25).maxPerDay((short) 5).build();

        PreSolveCheckResult result = validator.validate(
                teachingSlots, rooms, List.of(lesson), Map.of(10L, Set.of(1L)),
                Map.of(10L, 35), Map.of(), teacherMap, classGroupMap, subjectMap, List.of()
        );
        assertThat(result.valid()).isFalse();
        assertThat(result.errors())
                .extracting(PreSolveIssue::code)
                .contains("CLASS_SLOT_SHORTAGE", "TEACHER_SLOT_SHORTAGE", "TEACHER_WEEKLY_OVERLOAD");
    }

    @Test
    void parallelLessonsSharingClass_doNotDoubleCountAgainstClassSlots() {
        // 19 regular periods + 2 parallel religion lessons (2 periods each) = 21 total slots if summed, 19+2? Let's use 18 + 2 = 20 <= 20
        Lesson regular = Lesson.builder().id(10L).teacherId(1L).subjectId(1L).periodsPerWeek((short) 18).maxPerDay((short) 4).build();
        Lesson relA = Lesson.builder().id(11L).teacherId(1L).subjectId(2L).periodsPerWeek((short) 2).maxPerDay((short) 1).build();
        Lesson relB = Lesson.builder().id(12L).teacherId(2L).subjectId(2L).periodsPerWeek((short) 2).maxPerDay((short) 1).build();

        PreSolveCheckResult result = validator.validate(
                teachingSlots, rooms, List.of(regular, relA, relB),
                Map.of(10L, Set.of(1L), 11L, Set.of(1L), 12L, Set.of(1L)),
                Map.of(10L, 35, 11L, 20, 12L, 15),
                Map.of(11L, "GROUP:1", 12L, "GROUP:1"),
                Map.of(1L, Teacher.builder().id(1L).fullName("T1").maxPeriodsWeek((short) 20).maxPeriodsDay((short) 4).active(true).build(),
                       2L, Teacher.builder().id(2L).fullName("T2").maxPeriodsWeek((short) 20).maxPeriodsDay((short) 4).active(true).build()),
                classGroupMap, subjectMap, List.of()
        );
        assertThat(result.valid()).isTrue();
    }

    @Test
    void missingRequiredRoomType_failsWithNoMatchingRoom() {
        Lesson labLesson = Lesson.builder().id(10L).teacherId(1L).subjectId(2L)
                .requiredRoomType(RoomType.SCIENCE_LAB).periodsPerWeek((short) 2).maxPerDay((short) 2).build();

        PreSolveCheckResult result = validator.validate(
                teachingSlots, rooms, List.of(labLesson), Map.of(10L, Set.of(1L)),
                Map.of(10L, 35), Map.of(), teacherMap, classGroupMap, subjectMap, List.of()
        );
        assertThat(result.valid()).isFalse();
        assertThat(result.errors())
                .extracting(PreSolveIssue::code)
                .contains("NO_MATCHING_ROOM");
    }

    @Test
    void lessonWithoutClasses_failsWithReadableMessage() {
        Lesson lesson = Lesson.builder().id(10L).teacherId(1L).subjectId(1L).periodsPerWeek((short) 3).maxPerDay((short) 1).build();

        PreSolveCheckResult result = validator.validate(
                teachingSlots, rooms, List.of(lesson), Map.of(),
                Map.of(), Map.of(), teacherMap, classGroupMap, subjectMap, List.of()
        );
        assertThat(result.valid()).isFalse();
        assertThat(result.errors())
                .extracting(PreSolveIssue::code)
                .containsExactly("LESSON_WITHOUT_CLASSES");
    }
}
