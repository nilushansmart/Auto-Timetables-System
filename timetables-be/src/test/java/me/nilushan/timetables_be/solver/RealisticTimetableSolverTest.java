package me.nilushan.timetables_be.solver;

import ai.timefold.solver.core.api.domain.solution.ConstraintWeightOverrides;
import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.solver.Solver;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.constructionheuristic.ConstructionHeuristicPhaseConfig;
import ai.timefold.solver.core.config.constructionheuristic.placer.QueuedEntityPlacerConfig;
import ai.timefold.solver.core.config.heuristic.selector.entity.EntitySelectorConfig;
import ai.timefold.solver.core.config.heuristic.selector.move.generic.ChangeMoveSelectorConfig;
import ai.timefold.solver.core.config.heuristic.selector.value.ValueSelectorConfig;
import ai.timefold.solver.core.config.localsearch.LocalSearchPhaseConfig;
import ai.timefold.solver.core.config.solver.EnvironmentMode;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.core.config.solver.termination.TerminationConfig;
import me.nilushan.timetables_be.model.enums.AvailabilityKind;
import me.nilushan.timetables_be.model.enums.RoomType;
import me.nilushan.timetables_be.solver.constraints.ConstraintCodes;
import me.nilushan.timetables_be.solver.constraints.TimetableConstraintProvider;
import me.nilushan.timetables_be.solver.domain.*;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Benchmark & feasibility verification on a realistic school dataset:
 * 30 teachers, 20 classes, 25 rooms, 5 days x 8 periods (40 teaching slots/week), 760 occurrences.
 */
class RealisticTimetableSolverTest {

    @Test
    void solveRealistic30Teachers20Classes_achievesZeroHardViolations() {
        List<SolverTimeSlot> timeSlots = new ArrayList<>();
        long slotId = 1L;
        for (short d = 1; d <= 5; d++) {
            for (int p = 1; p <= 8; p++) {
                timeSlots.add(SolverTimeSlot.builder()
                        .id(slotId++)
                        .dayOfWeek(d)
                        .periodNo((short) p)
                        .firstPeriodOfDay(p == 1)
                        .lastPeriodOfDay(p == 8)
                        .teachingPeriodIndexOnDay(p - 1)
                        .build());
            }
        }

        // 25 Rooms (20 classrooms + 3 science labs + 2 ICT labs)
        List<SolverRoom> rooms = new ArrayList<>();
        long roomId = 1L;
        for (int r = 1; r <= 20; r++) {
            rooms.add(SolverRoom.builder().id(roomId++).name("Classroom " + r).type(RoomType.CLASSROOM).capacity((short) 45).build());
        }
        for (int r = 1; r <= 3; r++) {
            rooms.add(SolverRoom.builder().id(roomId++).name("Sci Lab " + r).type(RoomType.SCIENCE_LAB).capacity((short) 45).build());
        }
        for (int r = 1; r <= 2; r++) {
            rooms.add(SolverRoom.builder().id(roomId++).name("ICT Lab " + r).type(RoomType.ICT_LAB).capacity((short) 45).build());
        }

        List<SolverTeacher> teachers = new ArrayList<>();
        int[] teacherLoads = new int[30];
        for (long t = 1; t <= 30; t++) {
            teachers.add(SolverTeacher.builder()
                    .id(t)
                    .fullName("Teacher " + t)
                    .shortCode("T" + t)
                    .maxPeriodsWeek((short) 30)
                    .maxPeriodsDay((short) 6)
                    .build());
        }

        List<SolverTeacherAvailability> availabilities = new ArrayList<>();
        for (int t = 1; t <= 30; t++) {
            int slotIdx1 = (t * 3) % timeSlots.size();
            int slotIdx2 = (t * 7 + 5) % timeSlots.size();
            availabilities.add(SolverTeacherAvailability.builder()
                    .teacherId((long) t).timeSlotId(timeSlots.get(slotIdx1).getId()).kind(AvailabilityKind.UNAVAILABLE).build());
            if (slotIdx2 != slotIdx1) {
                availabilities.add(SolverTeacherAvailability.builder()
                        .teacherId((long) t).timeSlotId(timeSlots.get(slotIdx2).getId()).kind(AvailabilityKind.UNAVAILABLE).build());
            }
        }

        List<SolverClassGroup> classGroups = new ArrayList<>();
        for (long c = 1; c <= 20; c++) {
            classGroups.add(SolverClassGroup.builder()
                    .id(c)
                    .name("Grade " + (6 + ((c - 1) / 4)) + "-" + (char) ('A' + ((c - 1) % 4)))
                    .gradeId(1L + ((c - 1) / 4))
                    .studentCount((short) 38)
                    .build());
        }

        List<SolverSubject> subjects = List.of(
                SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").heavy(true).build(),
                SolverSubject.builder().id(2L).code("SCI").nameEn("Science").heavy(true).build(),
                SolverSubject.builder().id(3L).code("SIN").nameEn("Sinhala").heavy(false).build(),
                SolverSubject.builder().id(4L).code("ENG").nameEn("English").heavy(false).build(),
                SolverSubject.builder().id(5L).code("HIST").nameEn("History").heavy(false).build(),
                SolverSubject.builder().id(6L).code("GEOG").nameEn("Geography").heavy(false).build(),
                SolverSubject.builder().id(7L).code("ICT").nameEn("ICT").heavy(true).practical(true).build(),
                SolverSubject.builder().id(8L).code("CIT").nameEn("Civic Education").heavy(false).build(),
                SolverSubject.builder().id(9L).code("HEA").nameEn("Health & PE").heavy(false).build(),
                SolverSubject.builder().id(10L).code("ART").nameEn("Aesthetic").heavy(false).practical(true).build()
        );
        int[] subjectPeriods = {6, 6, 5, 5, 3, 3, 3, 3, 2, 2};
        short[] subjectMaxPerDay = {2, 2, 1, 1, 1, 1, 1, 1, 1, 1};

        List<LessonOccurrence> occurrences = new ArrayList<>();
        long nextOccId = 1L;
        long nextLessonId = 1L;
        for (int s = 0; s < 10; s++) {
            SolverSubject subject = subjects.get(s);
            int periods = subjectPeriods[s];
            for (int c = 0; c < 20; c++) {
                int bestTeacherIdx = 0;
                for (int t = 1; t < 30; t++) {
                    if (teacherLoads[t] < teacherLoads[bestTeacherIdx]) {
                        bestTeacherIdx = t;
                    }
                }
                teacherLoads[bestTeacherIdx] += periods;

                SolverTeacher teacher = teachers.get(bestTeacherIdx);
                SolverClassGroup cg = classGroups.get(c);
                Long classId = cg.getId();
                // Assign homeroom classroom initially (Local Search remains free to change/swap rooms)
                SolverRoom initialRoom = rooms.get(c % 20);
                long lessonId = nextLessonId++;
                for (int p = 0; p < periods; p++) {
                    occurrences.add(LessonOccurrence.builder()
                            .id(nextOccId++)
                            .lessonId(lessonId)
                            .occurrenceIndex(p)
                            .teacher(teacher)
                            .subject(subject)
                            .classGroupIds(Set.of(classId))
                            .maxPerDay(subjectMaxPerDay[s])
                            .requiredCapacity(38)
                            .eligibleTimeSlots(timeSlots)
                            .eligibleRooms(rooms)
                            .room(initialRoom)
                            .build());
                }
            }
        }

        ConstraintWeightOverrides<HardSoftScore> weightOverrides = ConstraintWeightOverrides.of(Map.of(
                ConstraintCodes.SUBJECT_MAX_PER_DAY, HardSoftScore.ofSoft(10),
                ConstraintCodes.HEAVY_SUBJECT_LAST_PERIOD, HardSoftScore.ofSoft(5),
                ConstraintCodes.TEACHER_MINIMIZE_GAPS, HardSoftScore.ofSoft(3),
                ConstraintCodes.TEACHER_BALANCE_LOAD, HardSoftScore.ofSoft(2)
        ));

        TimetableSolution problem = TimetableSolution.builder()
                .teachers(teachers)
                .classGroups(classGroups)
                .subjects(subjects)
                .timeSlots(timeSlots)
                .rooms(rooms)
                .teacherAvailabilities(availabilities)
                .lessonOccurrences(occurrences)
                .constraintWeightOverrides(weightOverrides)
                .build();

        SolverConfig solverConfig = new SolverConfig()
                .withEnvironmentMode(EnvironmentMode.REPRODUCIBLE)
                .withSolutionClass(TimetableSolution.class)
                .withEntityClasses(LessonOccurrence.class)
                .withConstraintProviderClass(TimetableConstraintProvider.class)
                .withPhases(
                        new ConstructionHeuristicPhaseConfig()
                                .withEntityPlacerConfig(new QueuedEntityPlacerConfig()
                                        .withEntitySelectorConfig(new EntitySelectorConfig(LessonOccurrence.class).withId("rmPlacer"))
                                        .withMoveSelectorConfigs(new ChangeMoveSelectorConfig()
                                                .withEntitySelectorConfig(new EntitySelectorConfig().withMimicSelectorRef("rmPlacer"))
                                                .withValueSelectorConfig(new ValueSelectorConfig("room")))),
                        new ConstructionHeuristicPhaseConfig()
                                .withEntityPlacerConfig(new QueuedEntityPlacerConfig()
                                        .withEntitySelectorConfig(new EntitySelectorConfig(LessonOccurrence.class).withId("tsPlacer"))
                                        .withMoveSelectorConfigs(new ChangeMoveSelectorConfig()
                                                .withEntitySelectorConfig(new EntitySelectorConfig().withMimicSelectorRef("tsPlacer"))
                                                .withValueSelectorConfig(new ValueSelectorConfig("timeSlot")))),
                        new LocalSearchPhaseConfig()
                )
                .withTerminationConfig(new TerminationConfig()
                        .withSpentLimit(Duration.ofSeconds(15))
                        .withUnimprovedSpentLimit(Duration.ofSeconds(5)));

        Solver<TimetableSolution> solver = SolverFactory.<TimetableSolution>create(solverConfig).buildSolver();

        long startMs = System.currentTimeMillis();
        TimetableSolution solved = solver.solve(problem);
        long elapsedMs = System.currentTimeMillis() - startMs;

        System.out.printf("REALISTIC 30x20 SOLVE COMPLETE: occurrences=%d, elapsedMs=%d, score=%s%n",
                solved.getLessonOccurrences().size(), elapsedMs, solved.getScore());

        assertThat(solved.getScore()).isNotNull();
        assertThat(solved.getScore().hardScore()).isZero();
        assertThat(solved.getLessonOccurrences()).allSatisfy(occ -> {
            assertThat(occ.getTimeSlot()).isNotNull();
            assertThat(occ.getRoom()).isNotNull();
        });
    }
}
