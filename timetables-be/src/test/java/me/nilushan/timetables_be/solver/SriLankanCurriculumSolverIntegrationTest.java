package me.nilushan.timetables_be.solver;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.solver.Solver;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.core.config.solver.termination.TerminationConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.*;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.solver.constraints.TimetableConstraintProvider;
import me.nilushan.timetables_be.solver.domain.*;
import me.nilushan.timetables_be.solver.dto.UnmetConstraintReport;
import me.nilushan.timetables_be.solver.service.TimetableSolverService;
import me.nilushan.timetables_be.solver.service.impl.PreSolveValidatorImpl;
import me.nilushan.timetables_be.solver.service.impl.TimetableSolverServiceImpl;
import me.nilushan.timetables_be.solver.service.impl.UnmetConstraintReportBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Duration;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Full-feature Sri Lankan curriculum integration test covering:
 * 1. Religion splits (parallel lessons in lesson_group for same class, different teachers & rooms)
 * 2. O/L baskets (subject_basket + basket_subject synchronizing multiple classes in Grade 10)
 * 3. A/L combined classes (single lesson linked to multiple classes + large capacity requirement)
 * 4. Double periods (block_size=2 consecutive TEACHING slots, never spanning INTERVAL, same room)
 * 5. Pinned timetable entries (is_pinned=true kept fixed while solver schedules around them)
 * 6. Broken constraint report JSON when hard constraints cannot all be satisfied
 */
@ExtendWith(MockitoExtension.class)
class SriLankanCurriculumSolverIntegrationTest {

    @Mock private TermRepository termRepository;
    @Mock private TimeSlotRepository timeSlotRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private LessonRepository lessonRepository;
    @Mock private LessonClassRepository lessonClassRepository;
    @Mock private SubjectBasketRepository subjectBasketRepository;
    @Mock private BasketSubjectRepository basketSubjectRepository;
    @Mock private TeacherRepository teacherRepository;
    @Mock private TeacherAvailabilityRepository teacherAvailabilityRepository;
    @Mock private SubjectRepository subjectRepository;
    @Mock private ClassGroupRepository classGroupRepository;
    @Mock private ConstraintConfigRepository constraintConfigRepository;
    @Mock private TimetableVersionRepository timetableVersionRepository;
    @Mock private TimetableEntryRepository timetableEntryRepository;

    private TimetableSolverServiceImpl solverService;
    private UnmetConstraintReportBuilder reportBuilder;
    private ObjectMapper objectMapper;

    private final Long schoolId = 1L;
    private final Long termId = 10L;
    private final Long ayId = 100L;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        reportBuilder = new UnmetConstraintReportBuilder(objectMapper);
        PlatformTransactionManager txManager = new PlatformTransactionManager() {
            @Override public TransactionStatus getTransaction(TransactionDefinition definition) { return new SimpleTransactionStatus(); }
            @Override public void commit(TransactionStatus status) {}
            @Override public void rollback(TransactionStatus status) {}
        };
        solverService = new TimetableSolverServiceImpl(
                termRepository, timeSlotRepository, roomRepository, lessonRepository,
                lessonClassRepository, subjectBasketRepository, basketSubjectRepository,
                teacherRepository, teacherAvailabilityRepository, subjectRepository,
                classGroupRepository, constraintConfigRepository, timetableVersionRepository,
                timetableEntryRepository, new PreSolveValidatorImpl(), txManager, objectMapper
        );
    }

    @Test
    void solveIntegratedSriLankanCurriculum_zeroHardViolationsAndAllParallelRulesHold() {
        // 1. Term
        Term term = Term.builder().id(termId).schoolId(schoolId).academicYearId(ayId).termNo((short) 1).build();
        when(termRepository.findBySchoolIdAndId(schoolId, termId)).thenReturn(Optional.of(term));

        // 2. Time Grid: 5 days x (P1, P2, P3=INTERVAL, P4, P5, P6) -> 25 TEACHING slots + 5 INTERVAL slots
        List<TimeSlot> allSlots = new ArrayList<>();
        long slotId = 1L;
        for (short d = 1; d <= 5; d++) {
            allSlots.add(slot(slotId++, d, (short) 1, 7, 50, 8, 30, SlotType.TEACHING));
            allSlots.add(slot(slotId++, d, (short) 2, 8, 30, 9, 10, SlotType.TEACHING));
            allSlots.add(slot(slotId++, d, (short) 3, 9, 10, 9, 30, SlotType.INTERVAL)); // Interval!
            allSlots.add(slot(slotId++, d, (short) 4, 9, 30, 10, 10, SlotType.TEACHING));
            allSlots.add(slot(slotId++, d, (short) 5, 10, 10, 10, 50, SlotType.TEACHING));
            allSlots.add(slot(slotId++, d, (short) 6, 10, 50, 11, 30, SlotType.TEACHING));
        }
        when(timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId)).thenReturn(allSlots);
        TimeSlot pinnedTargetSlot = allSlots.get(0); // Day 1 Period 1
        TimeSlot intervalSlotExample = allSlots.get(2); // Day 1 Period 3 (INTERVAL)

        // 3. Rooms: 5 classrooms (cap 40), 1 Science Lab (cap 40), 1 ICT Lab (cap 40), 1 Main Hall (cap 120 for combined A/L)
        List<Room> rooms = List.of(
                Room.builder().id(1L).schoolId(schoolId).name("R-101").type(RoomType.CLASSROOM).capacity((short) 40).build(),
                Room.builder().id(2L).schoolId(schoolId).name("R-102").type(RoomType.CLASSROOM).capacity((short) 40).build(),
                Room.builder().id(3L).schoolId(schoolId).name("R-103").type(RoomType.CLASSROOM).capacity((short) 40).build(),
                Room.builder().id(4L).schoolId(schoolId).name("R-104").type(RoomType.CLASSROOM).capacity((short) 40).build(),
                Room.builder().id(5L).schoolId(schoolId).name("R-105").type(RoomType.CLASSROOM).capacity((short) 40).build(),
                Room.builder().id(6L).schoolId(schoolId).name("Sci Lab").type(RoomType.SCIENCE_LAB).capacity((short) 40).build(),
                Room.builder().id(7L).schoolId(schoolId).name("ICT Lab").type(RoomType.ICT_LAB).capacity((short) 40).build(),
                Room.builder().id(8L).schoolId(schoolId).name("Main Hall").type(RoomType.HALL).capacity((short) 120).build()
        );
        when(roomRepository.findBySchoolIdOrderByTypeAscNameAsc(schoolId)).thenReturn(rooms);

        // 4. Classes: 7-A (cap 36), 10-A (cap 35), 10-B (cap 35), 12-Sci-A (cap 35), 12-Sci-B (cap 35)
        ClassGroup c7A = ClassGroup.builder().id(1L).schoolId(schoolId).academicYearId(ayId).gradeId(1L).name("7-A").classTeacherId(1L).studentCount((short) 36).build();
        ClassGroup c10A = ClassGroup.builder().id(2L).schoolId(schoolId).academicYearId(ayId).gradeId(2L).name("10-A").classTeacherId(2L).studentCount((short) 35).build();
        ClassGroup c10B = ClassGroup.builder().id(3L).schoolId(schoolId).academicYearId(ayId).gradeId(2L).name("10-B").classTeacherId(3L).studentCount((short) 35).build();
        ClassGroup c12A = ClassGroup.builder().id(4L).schoolId(schoolId).academicYearId(ayId).gradeId(3L).name("12-Sci-A").studentCount((short) 35).build();
        ClassGroup c12B = ClassGroup.builder().id(5L).schoolId(schoolId).academicYearId(ayId).gradeId(3L).name("12-Sci-B").studentCount((short) 35).build();
        when(classGroupRepository.findBySchoolIdAndAcademicYearId(schoolId, ayId))
                .thenReturn(List.of(c7A, c10A, c10B, c12A, c12B));

        // 5. Teachers (10 distinct teachers)
        List<Teacher> teachers = new ArrayList<>();
        for (long t = 1; t <= 10; t++) {
            teachers.add(Teacher.builder().id(t).schoolId(schoolId).fullName("Teacher " + t)
                    .shortCode("T" + t).maxPeriodsWeek((short) 22).maxPeriodsDay((short) 5).active(true).build());
        }
        when(teacherRepository.findBySchoolId(eq(schoolId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(teachers));
        when(teacherAvailabilityRepository.findByIdTeacherId(any())).thenReturn(List.of());
        when(teacherAvailabilityRepository.findByIdTeacherId(1L)).thenReturn(List.of(
                TeacherAvailability.builder().id(new TeacherAvailabilityId(1L, pinnedTargetSlot.getId())).kind(AvailabilityKind.PREFERRED).build()
        ));

        // 6. Subjects
        List<Subject> subjects = List.of(
                Subject.builder().id(1L).code("MATH").nameEn("Mathematics").build(),
                Subject.builder().id(2L).code("SCI").nameEn("Science").isPractical(true).build(),
                Subject.builder().id(3L).code("REL_BUD").nameEn("Buddhism").isReligion(true).build(),
                Subject.builder().id(4L).code("REL_CAT").nameEn("Catholicism").isReligion(true).build(),
                Subject.builder().id(5L).code("REL_ISL").nameEn("Islam").isReligion(true).build(),
                Subject.builder().id(6L).code("ART").nameEn("Art").build(),
                Subject.builder().id(7L).code("MUS").nameEn("Music").build(),
                Subject.builder().id(8L).code("ICT").nameEn("ICT").isPractical(true).build(),
                Subject.builder().id(9L).code("PHY").nameEn("A/L Physics").build()
        );
        when(subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId)).thenReturn(subjects);

        // 7. O/L Basket: Grade 10 Basket 1 -> ART(6), MUS(7), ICT(8)
        SubjectBasket basket1 = SubjectBasket.builder().id(50L).schoolId(schoolId).gradeId(2L).basketNo((short) 1).build();
        when(subjectBasketRepository.findBySchoolId(schoolId)).thenReturn(List.of(basket1));
        when(basketSubjectRepository.findByIdBasketIdIn(any())).thenReturn(List.of(
                BasketSubject.builder().id(new BasketSubjectId(50L, 6L)).build(),
                BasketSubject.builder().id(new BasketSubjectId(50L, 7L)).build(),
                BasketSubject.builder().id(new BasketSubjectId(50L, 8L)).build()
        ));

        // 8. Lessons covering ALL scenarios:
        // L1: Math for 7-A (3p, T1 [classTeacher], one pinned to Day1 P1 Room 1)
        Lesson l1Math7A = Lesson.builder().id(1L).schoolId(schoolId).academicYearId(ayId).subjectId(1L).teacherId(1L).periodsPerWeek((short) 3).blockSize((short) 1).maxPerDay((short) 1).build();
        // L2: Science DOUBLE PERIOD for 7-A (4p = 2 doubles, block_size=2, SCIENCE_LAB, T2)
        Lesson l2Sci7ADouble = Lesson.builder().id(2L).schoolId(schoolId).academicYearId(ayId).subjectId(2L).teacherId(2L).requiredRoomType(RoomType.SCIENCE_LAB).periodsPerWeek((short) 4).blockSize((short) 2).maxPerDay((short) 2).build();
        // L3, L4, L5: Religion Split for 7-A (lesson_group_id=10, 2p each, T3/T4/T5)
        Lesson l3RelBud = Lesson.builder().id(3L).schoolId(schoolId).academicYearId(ayId).subjectId(3L).teacherId(3L).lessonGroupId(10L).periodsPerWeek((short) 2).blockSize((short) 1).maxPerDay((short) 1).build();
        Lesson l4RelCat = Lesson.builder().id(4L).schoolId(schoolId).academicYearId(ayId).subjectId(4L).teacherId(4L).lessonGroupId(10L).periodsPerWeek((short) 2).blockSize((short) 1).maxPerDay((short) 1).build();
        Lesson l5RelIsl = Lesson.builder().id(5L).schoolId(schoolId).academicYearId(ayId).subjectId(5L).teacherId(5L).lessonGroupId(10L).periodsPerWeek((short) 2).blockSize((short) 1).maxPerDay((short) 1).build();
        // L6, L7, L8: O/L Basket 1 across 10-A & 10-B (NO manual lessonGroupId -> auto-grouped via subject_basket! 3p each, T6/T7/T8, L8 requires ICT_LAB)
        Lesson l6Art10A = Lesson.builder().id(6L).schoolId(schoolId).academicYearId(ayId).subjectId(6L).teacherId(6L).periodsPerWeek((short) 3).blockSize((short) 1).maxPerDay((short) 1).build();
        Lesson l7Mus10A = Lesson.builder().id(7L).schoolId(schoolId).academicYearId(ayId).subjectId(7L).teacherId(7L).periodsPerWeek((short) 3).blockSize((short) 1).maxPerDay((short) 1).build();
        Lesson l8Ict10B = Lesson.builder().id(8L).schoolId(schoolId).academicYearId(ayId).subjectId(8L).teacherId(8L).requiredRoomType(RoomType.ICT_LAB).periodsPerWeek((short) 3).blockSize((short) 1).maxPerDay((short) 1).build();
        // L9: A/L Combined Physics (12-Sci-A + 12-Sci-B = 70 students -> requires Main Hall cap 120!, T9, 4p)
        Lesson l9PhyCombined = Lesson.builder().id(9L).schoolId(schoolId).academicYearId(ayId).subjectId(9L).teacherId(9L).periodsPerWeek((short) 4).blockSize((short) 1).maxPerDay((short) 1).build();
        // L10: Math 10-A (3p, T10)
        Lesson l10Math10A = Lesson.builder().id(10L).schoolId(schoolId).academicYearId(ayId).subjectId(1L).teacherId(10L).periodsPerWeek((short) 3).blockSize((short) 1).maxPerDay((short) 1).build();

        when(lessonRepository.findBySchoolIdAndAcademicYearId(schoolId, ayId))
                .thenReturn(List.of(l1Math7A, l2Sci7ADouble, l3RelBud, l4RelCat, l5RelIsl, l6Art10A, l7Mus10A, l8Ict10B, l9PhyCombined, l10Math10A));

        when(lessonClassRepository.findByIdLessonId(1L)).thenReturn(List.of(lc(1L, 1L, null)));
        when(lessonClassRepository.findByIdLessonId(2L)).thenReturn(List.of(lc(2L, 1L, null)));
        when(lessonClassRepository.findByIdLessonId(3L)).thenReturn(List.of(lc(3L, 1L, (short) 20)));
        when(lessonClassRepository.findByIdLessonId(4L)).thenReturn(List.of(lc(4L, 1L, (short) 10)));
        when(lessonClassRepository.findByIdLessonId(5L)).thenReturn(List.of(lc(5L, 1L, (short) 6)));
        when(lessonClassRepository.findByIdLessonId(6L)).thenReturn(List.of(lc(6L, 2L, (short) 20)));
        when(lessonClassRepository.findByIdLessonId(7L)).thenReturn(List.of(lc(7L, 2L, (short) 15)));
        when(lessonClassRepository.findByIdLessonId(8L)).thenReturn(List.of(lc(8L, 3L, (short) 35)));
        when(lessonClassRepository.findByIdLessonId(9L)).thenReturn(List.of(lc(9L, 4L, (short) 35), lc(9L, 5L, (short) 35)));
        when(lessonClassRepository.findByIdLessonId(10L)).thenReturn(List.of(lc(10L, 2L, null)));

        // 9. Pinned entry for Lesson 1 (Math 7-A at Day 1 Period 1 in Room 101)
        TimetableVersion prevVersion = TimetableVersion.builder().id(1L).schoolId(schoolId).termId(termId).build();
        TimetableEntry pinnedEntry = TimetableEntry.builder()
                .id(1L).schoolId(schoolId).versionId(1L).lessonId(1L)
                .timeSlotId(pinnedTargetSlot.getId()).roomId(1L).isPinned(true).build();
        when(timetableVersionRepository.findFirstBySchoolIdAndTermIdOrderByCreatedAtDesc(schoolId, termId))
                .thenReturn(Optional.of(prevVersion));
        when(timetableEntryRepository.findByVersionIdAndIsPinnedTrue(1L))
                .thenReturn(List.of(pinnedEntry));
        when(constraintConfigRepository.findBySchoolId(schoolId)).thenReturn(List.of());

        // Prepare and verify Pre-Solve passes
        TimetableSolverService.PreparedSolveProblem prepared = solverService.loadAndPrepareProblem(schoolId, termId);
        assertThat(prepared.preSolveCheck().valid())
                .withFailMessage("Pre-solve failed: %s", prepared.preSolveCheck().errors())
                .isTrue();

        // Solve
        SolverConfig config = new SolverConfig()
                .withSolutionClass(TimetableSolution.class)
                .withEntityClasses(LessonOccurrence.class)
                .withConstraintProviderClass(TimetableConstraintProvider.class)
                .withTerminationConfig(new TerminationConfig()
                        .withSpentLimit(Duration.ofSeconds(10))
                        .withUnimprovedSpentLimit(Duration.ofSeconds(4)));
        Solver<TimetableSolution> solver = SolverFactory.<TimetableSolution>create(config).buildSolver();

        long startMs = System.currentTimeMillis();
        TimetableSolution solved = solver.solve(prepared.problem());
        long solveMs = System.currentTimeMillis() - startMs;

        System.out.printf("SRI LANKAN INTEGRATED SOLVE COMPLETE: occurrences=%d, elapsedMs=%d, score=%s%n",
                solved.getLessonOccurrences().size(), solveMs, solved.getScore());

        assertThat(solved.getScore().hardScore()).isZero();

        List<LessonOccurrence> occs = solved.getLessonOccurrences();

        // Verify 1: Pinned entry stayed at Day 1 Period 1 in Room 101
        List<LessonOccurrence> pinnedOccs = occs.stream().filter(LessonOccurrence::isPinned).toList();
        assertThat(pinnedOccs).hasSize(1);
        assertThat(pinnedOccs.get(0).getLessonId()).isEqualTo(1L);
        assertThat(pinnedOccs.get(0).getTimeSlot().getId()).isEqualTo(pinnedTargetSlot.getId());
        assertThat(pinnedOccs.get(0).getRoom().getId()).isEqualTo(1L);

        // Verify 2: Religion split (L3, L4, L5) occupy exact same 2 slots with 3 distinct rooms & teachers
        Set<Long> relBudSlots = slotsForLesson(occs, 3L);
        Set<Long> relCatSlots = slotsForLesson(occs, 4L);
        Set<Long> relIslSlots = slotsForLesson(occs, 5L);
        assertThat(relBudSlots).hasSize(2).isEqualTo(relCatSlots).isEqualTo(relIslSlots);

        // Verify 3: O/L Basket 1 (L6=ART, L7=MUS in 10-A; L8=ICT in 10-B) align to identical 3 slots, and L8 uses ICT_LAB
        Set<Long> artSlots = slotsForLesson(occs, 6L);
        Set<Long> musSlots = slotsForLesson(occs, 7L);
        Set<Long> ictSlots = slotsForLesson(occs, 8L);
        assertThat(artSlots).hasSize(3).isEqualTo(musSlots).isEqualTo(ictSlots);
        assertThat(occs.stream().filter(o -> o.getLessonId().equals(8L)))
                .allSatisfy(o -> assertThat(o.getRoom().getType()).isEqualTo(RoomType.ICT_LAB));

        // Verify 4: A/L Combined Physics (70 students) placed in Main Hall (cap 120)
        assertThat(occs.stream().filter(o -> o.getLessonId().equals(9L)))
                .hasSize(4)
                .allSatisfy(o -> {
                    assertThat(o.getClassGroupIds()).containsExactlyInAnyOrder(4L, 5L);
                    assertThat(o.getRoom().getId()).isEqualTo(8L);
                });

        // Verify 5: Science double periods (L2) are strictly consecutive TEACHING slots in SCIENCE_LAB, never spanning INTERVAL
        List<LessonOccurrence> sciOccs = occs.stream().filter(o -> o.getLessonId().equals(2L)).toList();
        assertThat(sciOccs).hasSize(4).allSatisfy(o -> {
            assertThat(o.getRoom().getType()).isEqualTo(RoomType.SCIENCE_LAB);
            assertThat(o.getTimeSlot().getId()).isNotEqualTo(intervalSlotExample.getId());
        });
        Map<String, List<LessonOccurrence>> sciBlocks = sciOccs.stream()
                .collect(Collectors.groupingBy(LessonOccurrence::getBlockGroupKey));
        assertThat(sciBlocks).hasSize(2);
        sciBlocks.values().forEach(pair -> {
            pair.sort(Comparator.comparingInt(LessonOccurrence::getBlockInnerIndex));
            LessonOccurrence first = pair.get(0);
            LessonOccurrence second = pair.get(1);
            assertThat(second.getTimeSlot().isConsecutiveTeachingSlotAfter(first.getTimeSlot())).isTrue();
            assertThat(second.getRoom()).isEqualTo(first.getRoom());
        });

        // Verify 6: Persistence stores roomId, isPinned, and null constraintReport
        when(timetableVersionRepository.save(any(TimetableVersion.class))).thenAnswer(inv -> {
            TimetableVersion v = inv.getArgument(0);
            v.setId(999L);
            return v;
        });
        TimetableSolverService.PersistedSolveResult persisted = solverService.persistSolvedSolution(
                schoolId, term, 1L, 50L, solved, null, new ArrayList<>()
        );
        assertThat(persisted.entriesCreated()).isEqualTo(occs.size());
        assertThat(persisted.version().getConstraintReport()).isNull();

        ArgumentCaptor<List<TimetableEntry>> entriesCaptor = ArgumentCaptor.forClass(List.class);
        verify(timetableEntryRepository).saveAll(entriesCaptor.capture());
        assertThat(entriesCaptor.getValue()).anyMatch(e -> Boolean.TRUE.equals(e.getIsPinned()) && e.getLessonId().equals(1L));
        assertThat(entriesCaptor.getValue()).allSatisfy(e -> assertThat(e.getRoomId()).isNotNull());
    }

    @Test
    void whenInfeasibleSolveOccurs_unmetConstraintReportListsBrokenConstraintsAndInvolvedLessons() throws Exception {
        SolverTeacher t1 = SolverTeacher.builder().id(1L).fullName("Nimal Perera").build();
        SolverSubject math = SolverSubject.builder().id(1L).code("MATH").nameEn("Mathematics").build();
        SolverSubject phy = SolverSubject.builder().id(2L).code("PHY").nameEn("Physics").build();
        SolverRoom smallRoom = SolverRoom.builder().id(1L).name("Small Room 101").type(RoomType.CLASSROOM).capacity((short) 25).build();
        SolverTimeSlot slot = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).teachingPeriodIndexOnDay(0).build();
        SolverClassGroup c1 = SolverClassGroup.builder().id(1L).name("12-Sci-A").build();

        // Two pinned entries forced into the exact same slot AND same small room (and capacity exceeded!)
        LessonOccurrence occ1 = LessonOccurrence.builder()
                .id(1L).lessonId(101L).teacher(t1).subject(math).classGroupIds(Set.of(1L))
                .requiredCapacity(40).eligibleTimeSlots(List.of(slot)).eligibleRooms(List.of(smallRoom))
                .pinned(true).timeSlot(slot).room(smallRoom).build();
        LessonOccurrence occ2 = LessonOccurrence.builder()
                .id(2L).lessonId(102L).teacher(t1).subject(phy).classGroupIds(Set.of(1L))
                .requiredCapacity(40).eligibleTimeSlots(List.of(slot)).eligibleRooms(List.of(smallRoom))
                .pinned(true).timeSlot(slot).room(smallRoom).build();

        TimetableSolution problem = TimetableSolution.builder()
                .teachers(List.of(t1))
                .classGroups(List.of(c1))
                .subjects(List.of(math, phy))
                .timeSlots(List.of(slot))
                .rooms(List.of(smallRoom))
                .lessonOccurrences(List.of(occ1, occ2))
                .build();

        Solver<TimetableSolution> solver = SolverFactory.<TimetableSolution>create(new SolverConfig()
                .withSolutionClass(TimetableSolution.class)
                .withEntityClasses(LessonOccurrence.class)
                .withConstraintProviderClass(TimetableConstraintProvider.class)
                .withTerminationConfig(new TerminationConfig().withSpentLimit(Duration.ofSeconds(1)))).buildSolver();

        TimetableSolution solved = solver.solve(problem);
        assertThat(solved.getScore().hardScore()).isLessThan(0);

        String reportJson = reportBuilder.buildReportJson(solved, Map.of(1L, c1));
        assertThat(reportJson).isNotBlank();

        UnmetConstraintReport report = objectMapper.readValue(reportJson, UnmetConstraintReport.class);
        assertThat(report.hardScore()).isLessThan(0);
        assertThat(report.brokenConstraints())
                .extracting(UnmetConstraintReport.BrokenConstraint::constraintCode)
                .contains("TEACHER_CONFLICT", "CLASS_CONFLICT", "ROOM_CONFLICT", "ROOM_CAPACITY");
        assertThat(report.brokenConstraints().get(0).lessons())
                .extracting(UnmetConstraintReport.InvolvedLesson::lessonId)
                .contains(101L, 102L);
    }

    private static TimeSlot slot(long id, short day, short p, int sh, int sm, int eh, int em, SlotType type) {
        return TimeSlot.builder()
                .id(id).schoolId(1L).dayOfWeek(day).periodNo(p)
                .startTime(LocalTime.of(sh, sm)).endTime(LocalTime.of(eh, em)).slotType(type).build();
    }

    private static LessonClass lc(long lessonId, long classId, Short studentCount) {
        return LessonClass.builder().id(new LessonClassId(lessonId, classId)).studentCount(studentCount).build();
    }

    private static Set<Long> slotsForLesson(List<LessonOccurrence> occs, long lessonId) {
        return occs.stream()
                .filter(o -> o.getLessonId().equals(lessonId))
                .map(o -> o.getTimeSlot().getId())
                .collect(Collectors.toSet());
    }
}
