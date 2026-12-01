package me.nilushan.timetables_be.solver;

import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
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
        teacherMap = Map.of(1L, Teacher.builder().id(1L).fullName("Kamal Perera").maxPeriodsWeek((short) 18).maxPeriodsDay((short) 4).active(true).build());
        classGroupMap = Map.of(1L, ClassGroup.builder().id(1L).name("7-A").build());
        subjectMap = Map.of(1L, Subject.builder().id(1L).code("MATH").nameEn("Mathematics").build());
    }

    @Test
    void validDataset_passesWithNoErrors() {
        Lesson lesson = Lesson.builder().id(10L).teacherId(1L).subjectId(1L).periodsPerWeek((short) 5).maxPerDay((short) 1).build();
        PreSolveCheckResult result = validator.validate(
                teachingSlots, List.of(lesson), Map.of(10L, Set.of(1L)),
                teacherMap, classGroupMap, subjectMap, List.of()
        );
        assertThat(result.valid()).isTrue();
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void teacherAssignedMoreThanAvailableSlots_failsWithReadableMessage() {
        // 20 total slots; make 16 unavailable -> 4 available, assign 6 periods
        List<TeacherAvailability> unavail = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            unavail.add(TeacherAvailability.builder()
                    .id(new TeacherAvailabilityId(1L, teachingSlots.get(i).getId()))
                    .kind(AvailabilityKind.UNAVAILABLE)
                    .build());
        }
        Lesson lesson = Lesson.builder().id(10L).teacherId(1L).subjectId(1L).periodsPerWeek((short) 6).maxPerDay((short) 2).build();

        PreSolveCheckResult result = validator.validate(
                teachingSlots, List.of(lesson), Map.of(10L, Set.of(1L)),
                teacherMap, classGroupMap, subjectMap, unavail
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
                teachingSlots, List.of(lesson), Map.of(10L, Set.of(1L)),
                teacherMap, classGroupMap, subjectMap, List.of()
        );
        assertThat(result.valid()).isFalse();
        assertThat(result.errors())
                .extracting(PreSolveIssue::code)
                .contains("CLASS_SLOT_SHORTAGE", "TEACHER_SLOT_SHORTAGE", "TEACHER_WEEKLY_OVERLOAD");
    }

    @Test
    void lessonWithoutClasses_failsWithReadableMessage() {
        Lesson lesson = Lesson.builder().id(10L).teacherId(1L).subjectId(1L).periodsPerWeek((short) 3).maxPerDay((short) 1).build();

        PreSolveCheckResult result = validator.validate(
                teachingSlots, List.of(lesson), Map.of(),
                teacherMap, classGroupMap, subjectMap, List.of()
        );
        assertThat(result.valid()).isFalse();
        assertThat(result.errors())
                .extracting(PreSolveIssue::code)
                .containsExactly("LESSON_WITHOUT_CLASSES");
    }
}
