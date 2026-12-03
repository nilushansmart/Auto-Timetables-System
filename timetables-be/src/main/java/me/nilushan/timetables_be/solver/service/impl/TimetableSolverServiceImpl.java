package me.nilushan.timetables_be.solver.service.impl;

import ai.timefold.solver.core.api.domain.solution.ConstraintWeightOverrides;
import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.SlotType;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.solver.constraints.ConstraintCodes;
import me.nilushan.timetables_be.solver.domain.*;
import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;
import me.nilushan.timetables_be.solver.dto.PreSolveIssue;
import me.nilushan.timetables_be.solver.service.PreSolveValidator;
import me.nilushan.timetables_be.solver.service.TimetableSolverService;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TimetableSolverServiceImpl implements TimetableSolverService {

    private static final Set<String> KNOWN_CONSTRAINT_CODES = Set.of(
            ConstraintCodes.TEACHER_CONFLICT,
            ConstraintCodes.CLASS_CONFLICT,
            ConstraintCodes.TEACHER_UNAVAILABLE,
            ConstraintCodes.TEACHER_MAX_PERIODS_DAY,
            ConstraintCodes.PARALLEL_GROUP_SYNC,
            ConstraintCodes.DOUBLE_PERIOD,
            ConstraintCodes.ROOM_CONFLICT,
            ConstraintCodes.ROOM_REQUIREMENT,
            ConstraintCodes.ROOM_CAPACITY,
            ConstraintCodes.SUBJECT_MAX_PER_DAY,
            ConstraintCodes.HEAVY_SUBJECT_LAST_PERIOD,
            ConstraintCodes.TEACHER_MINIMIZE_GAPS,
            ConstraintCodes.TEACHER_BALANCE_LOAD,
            ConstraintCodes.TEACHER_PREFERRED_SLOT,
            ConstraintCodes.CLASS_TEACHER_FIRST_PERIOD,
            ConstraintCodes.AVOID_SAME_SUBJECT_TWICE_DAY
    );

    private final TermRepository termRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final RoomRepository roomRepository;
    private final LessonRepository lessonRepository;
    private final LessonClassRepository lessonClassRepository;
    private final SubjectBasketRepository subjectBasketRepository;
    private final BasketSubjectRepository basketSubjectRepository;
    private final TeacherRepository teacherRepository;
    private final TeacherAvailabilityRepository teacherAvailabilityRepository;
    private final SubjectRepository subjectRepository;
    private final ClassGroupRepository classGroupRepository;
    private final ConstraintConfigRepository constraintConfigRepository;
    private final TimetableVersionRepository timetableVersionRepository;
    private final TimetableEntryRepository timetableEntryRepository;
    private final PreSolveValidator preSolveValidator;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;

    @Override
    public PreSolveCheckResult checkDataForTerm(Long termId) {
        Long schoolId = getRequiredSchoolId();
        LoadedSchoolData data = loadSchoolDataInReadTx(schoolId, termId);
        return preSolveValidator.validate(
                data.teachingSlots(),
                data.rooms(),
                data.lessons(),
                data.lessonClassIdsMap(),
                data.lessonRequiredCapacityMap(),
                data.lessonParallelGroupKeyMap(),
                data.teacherMap(),
                data.classGroupMap(),
                data.subjectMap(),
                data.availabilities()
        );
    }

    @Override
    public PreparedSolveProblem loadAndPrepareProblem(Long schoolId, Long termId) {
        LoadedSchoolData data = loadSchoolDataInReadTx(schoolId, termId);
        PreSolveCheckResult checkResult = preSolveValidator.validate(
                data.teachingSlots(),
                data.rooms(),
                data.lessons(),
                data.lessonClassIdsMap(),
                data.lessonRequiredCapacityMap(),
                data.lessonParallelGroupKeyMap(),
                data.teacherMap(),
                data.classGroupMap(),
                data.subjectMap(),
                data.availabilities()
        );
        if (!checkResult.valid()) {
            return new PreparedSolveProblem(data.term(), checkResult, null, Map.of());
        }
        TimetableSolution problem = buildPlanningProblem(data);
        Map<Long, SolverClassGroup> cgMap = problem.getClassGroups().stream()
                .collect(Collectors.toMap(SolverClassGroup::getId, Function.identity()));
        return new PreparedSolveProblem(data.term(), checkResult, problem, cgMap);
    }

    @Override
    public PersistedSolveResult persistSolvedSolution(
            Long schoolId,
            Term term,
            Long createdByUserId,
            Long solveJobId,
            TimetableSolution solved,
            String constraintReportJson,
            List<PreSolveIssue> warnings
    ) {
        HardSoftScore score = solved.getScore() != null ? solved.getScore() : HardSoftScore.ZERO;
        TransactionTemplate writeTx = new TransactionTemplate(transactionManager);
        return writeTx.execute(status -> {
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
            String versionName = String.format("Auto-Solved Term %d (%s)", term.getTermNo(), timestamp);

            TimetableVersion version = TimetableVersion.builder()
                    .schoolId(schoolId)
                    .termId(term.getId())
                    .solveJobId(solveJobId)
                    .name(versionName)
                    .status(VersionStatus.DRAFT)
                    .hardScore(score.hardScore())
                    .softScore(score.softScore())
                    .createdBy(createdByUserId)
                    .constraintReport(constraintReportJson)
                    .build();

            TimetableVersion savedVersion = timetableVersionRepository.save(version);

            List<TimetableEntry> entries = new ArrayList<>();
            Set<String> seenLessonSlotKeys = new HashSet<>();
            int skippedDuplicates = 0;
            int unassignedCount = 0;

            for (LessonOccurrence occ : solved.getLessonOccurrences()) {
                if (occ.getTimeSlot() == null) {
                    unassignedCount++;
                    continue;
                }
                String key = occ.getLessonId() + ":" + occ.getTimeSlot().getId();
                if (!seenLessonSlotKeys.add(key)) {
                    skippedDuplicates++;
                    continue;
                }
                Long resolvedRoomId = occ.getRoom() != null ? occ.getRoom().getId() : occ.getFixedRoomId();
                entries.add(TimetableEntry.builder()
                        .schoolId(schoolId)
                        .versionId(savedVersion.getId())
                        .lessonId(occ.getLessonId())
                        .timeSlotId(occ.getTimeSlot().getId())
                        .roomId(resolvedRoomId)
                        .isPinned(occ.isPinned())
                        .build());
            }

            if (unassignedCount > 0 && warnings != null) {
                warnings.add(new PreSolveIssue("UNASSIGNED_OCCURRENCES",
                        unassignedCount + " lesson occurrence(s) could not be assigned a slot."));
            }
            if (skippedDuplicates > 0 && warnings != null) {
                warnings.add(new PreSolveIssue("DUPLICATE_LESSON_SLOTS_SKIPPED",
                        skippedDuplicates + " duplicate lesson-slot occurrence(s) were skipped because the problem was infeasible."));
            }

            timetableEntryRepository.saveAll(entries);
            return new PersistedSolveResult(savedVersion, entries.size());
        });
    }

    private LoadedSchoolData loadSchoolDataInReadTx(Long schoolId, Long termId) {
        TransactionTemplate readTx = new TransactionTemplate(transactionManager);
        readTx.setReadOnly(true);
        return readTx.execute(status -> {
            Term term = termRepository.findBySchoolIdAndId(schoolId, termId)
                    .orElseThrow(() -> new ResourceNotFoundException("Term", termId));

            List<TimeSlot> allSlots = timeSlotRepository.findBySchoolIdOrderByDayOfWeekAscPeriodNoAsc(schoolId);
            List<TimeSlot> teachingSlots = allSlots.stream()
                    .filter(s -> s.getSlotType() == SlotType.TEACHING)
                    .toList();

            List<Room> rooms = roomRepository.findBySchoolIdOrderByTypeAscNameAsc(schoolId);
            List<Lesson> lessons = lessonRepository.findBySchoolIdAndAcademicYearId(schoolId, term.getAcademicYearId());

            List<Teacher> teachers = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent();
            Map<Long, Teacher> teacherMap = teachers.stream()
                    .collect(Collectors.toMap(Teacher::getId, Function.identity()));

            List<ClassGroup> classGroups = classGroupRepository.findBySchoolIdAndAcademicYearId(schoolId, term.getAcademicYearId());
            Map<Long, ClassGroup> classGroupMap = classGroups.stream()
                    .collect(Collectors.toMap(ClassGroup::getId, Function.identity()));

            List<Subject> subjects = subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId);
            Map<Long, Subject> subjectMap = subjects.stream()
                    .collect(Collectors.toMap(Subject::getId, Function.identity()));

            // Load O/L subject baskets: (gradeId, subjectId) -> basketId
            List<SubjectBasket> baskets = subjectBasketRepository.findBySchoolId(schoolId);
            Map<GradeSubjectKey, Long> basketByGradeAndSubject = new HashMap<>();
            if (!baskets.isEmpty()) {
                Map<Long, SubjectBasket> basketById = baskets.stream()
                        .collect(Collectors.toMap(SubjectBasket::getId, Function.identity()));
                List<BasketSubject> basketSubjects = basketSubjectRepository.findByIdBasketIdIn(basketById.keySet());
                for (BasketSubject bs : basketSubjects) {
                    SubjectBasket sb = basketById.get(bs.getId().getBasketId());
                    if (sb != null) {
                        basketByGradeAndSubject.put(
                                new GradeSubjectKey(sb.getGradeId(), bs.getId().getSubjectId()),
                                sb.getId()
                        );
                    }
                }
            }

            Map<Long, Set<Long>> lessonClassIdsMap = new HashMap<>();
            Map<Long, Integer> lessonRequiredCapacityMap = new HashMap<>();
            Map<Long, String> lessonParallelGroupKeyMap = new HashMap<>();

            for (Lesson lesson : lessons) {
                List<LessonClass> lcs = lessonClassRepository.findByIdLessonId(lesson.getId());
                Set<Long> classIds = lcs.stream()
                        .map(lc -> lc.getId().getClassGroupId())
                        .collect(Collectors.toCollection(LinkedHashSet::new));
                lessonClassIdsMap.put(lesson.getId(), classIds);

                int requiredCap = 0;
                Long gradeId = null;
                boolean singleGrade = true;
                for (LessonClass lc : lcs) {
                    ClassGroup cg = classGroupMap.get(lc.getId().getClassGroupId());
                    if (lc.getStudentCount() != null) {
                        requiredCap += lc.getStudentCount();
                    } else if (cg != null && cg.getStudentCount() != null) {
                        requiredCap += cg.getStudentCount();
                    }
                    if (cg != null) {
                        if (gradeId == null) {
                            gradeId = cg.getGradeId();
                        } else if (!gradeId.equals(cg.getGradeId())) {
                            singleGrade = false;
                        }
                    }
                }
                lessonRequiredCapacityMap.put(lesson.getId(), requiredCap);

                // Parallel group key: explicit lesson_group takes precedence, then grade-level O/L subject_basket
                if (lesson.getLessonGroupId() != null) {
                    lessonParallelGroupKeyMap.put(lesson.getId(), "GROUP:" + lesson.getLessonGroupId());
                } else if (singleGrade && gradeId != null) {
                    Long basketId = basketByGradeAndSubject.get(new GradeSubjectKey(gradeId, lesson.getSubjectId()));
                    if (basketId != null) {
                        lessonParallelGroupKeyMap.put(lesson.getId(), "BASKET:" + basketId);
                    }
                }
            }

            List<TeacherAvailability> availabilities = new ArrayList<>();
            for (Teacher t : teachers) {
                availabilities.addAll(teacherAvailabilityRepository.findByIdTeacherId(t.getId()));
            }

            List<ConstraintConfig> constraintConfigs = constraintConfigRepository.findBySchoolId(schoolId);

            // Load pinned entries from latest version of this term (if any)
            List<TimetableEntry> pinnedEntries = timetableVersionRepository
                    .findFirstBySchoolIdAndTermIdOrderByCreatedAtDesc(schoolId, termId)
                    .map(v -> timetableEntryRepository.findByVersionIdAndIsPinnedTrue(v.getId()))
                    .orElse(List.of());

            return new LoadedSchoolData(
                    term,
                    teachingSlots,
                    rooms,
                    lessons,
                    lessonClassIdsMap,
                    lessonRequiredCapacityMap,
                    lessonParallelGroupKeyMap,
                    teacherMap,
                    classGroupMap,
                    subjectMap,
                    availabilities,
                    constraintConfigs,
                    pinnedEntries
            );
        });
    }

    private TimetableSolution buildPlanningProblem(LoadedSchoolData data) {
        Map<Short, List<TimeSlot>> slotsByDay = data.teachingSlots().stream()
                .collect(Collectors.groupingBy(TimeSlot::getDayOfWeek));

        List<SolverTimeSlot> solverTimeSlots = new ArrayList<>(data.teachingSlots().size());
        Map<Long, SolverTimeSlot> solverTimeSlotById = new HashMap<>();
        for (Map.Entry<Short, List<TimeSlot>> dayEntry : slotsByDay.entrySet()) {
            List<TimeSlot> daySlots = dayEntry.getValue().stream()
                    .sorted(Comparator.comparing(TimeSlot::getPeriodNo))
                    .toList();
            int size = daySlots.size();
            for (int idx = 0; idx < size; idx++) {
                TimeSlot ts = daySlots.get(idx);
                SolverTimeSlot sts = SolverTimeSlot.builder()
                        .id(ts.getId())
                        .dayOfWeek(ts.getDayOfWeek())
                        .periodNo(ts.getPeriodNo())
                        .firstPeriodOfDay(idx == 0)
                        .lastPeriodOfDay(idx == size - 1)
                        .teachingPeriodIndexOnDay(idx)
                        .build();
                solverTimeSlots.add(sts);
                solverTimeSlotById.put(sts.getId(), sts);
            }
        }
        solverTimeSlots.sort(Comparator.comparing(SolverTimeSlot::getDayOfWeek)
                .thenComparing(SolverTimeSlot::getPeriodNo));

        List<SolverRoom> solverRooms = new ArrayList<>(data.rooms().size());
        Map<Long, SolverRoom> solverRoomById = new HashMap<>();
        for (Room r : data.rooms()) {
            SolverRoom sr = SolverRoom.builder()
                    .id(r.getId())
                    .name(r.getName())
                    .type(r.getType())
                    .capacity(r.getCapacity())
                    .build();
            solverRooms.add(sr);
            solverRoomById.put(sr.getId(), sr);
        }

        Map<Long, SolverTeacher> solverTeacherMap = new LinkedHashMap<>();
        for (Teacher t : data.teacherMap().values()) {
            solverTeacherMap.put(t.getId(), SolverTeacher.builder()
                    .id(t.getId())
                    .fullName(t.getFullName())
                    .shortCode(t.getShortCode())
                    .maxPeriodsWeek(t.getMaxPeriodsWeek())
                    .maxPeriodsDay(t.getMaxPeriodsDay())
                    .build());
        }

        List<SolverClassGroup> solverClassGroups = data.classGroupMap().values().stream()
                .map(cg -> SolverClassGroup.builder()
                        .id(cg.getId())
                        .name(cg.getName())
                        .gradeId(cg.getGradeId())
                        .streamId(cg.getStreamId())
                        .classTeacherId(cg.getClassTeacherId())
                        .studentCount(cg.getStudentCount())
                        .build())
                .toList();

        HeavySubjectMatcher heavyMatcher = buildHeavySubjectMatcher(data.constraintConfigs());
        Map<Long, SolverSubject> solverSubjectMap = new LinkedHashMap<>();
        for (Subject s : data.subjectMap().values()) {
            solverSubjectMap.put(s.getId(), SolverSubject.builder()
                    .id(s.getId())
                    .code(s.getCode())
                    .nameEn(s.getNameEn())
                    .heavy(heavyMatcher.isHeavy(s))
                    .religion(Boolean.TRUE.equals(s.getIsReligion()))
                    .practical(Boolean.TRUE.equals(s.getIsPractical()))
                    .build());
        }

        List<SolverTeacherAvailability> solverAvailabilities = data.availabilities().stream()
                .filter(a -> a.getId() != null)
                .map(a -> SolverTeacherAvailability.builder()
                        .teacherId(a.getId().getTeacherId())
                        .timeSlotId(a.getId().getTimeSlotId())
                        .kind(a.getKind())
                        .build())
                .toList();

        // Count lessons in each parallel group so ParallelGroupSyncConstraint knows expected simultaneous lessons
        Map<String, Integer> groupLessonCounts = new HashMap<>();
        for (String groupKey : data.lessonParallelGroupKeyMap().values()) {
            groupLessonCounts.merge(groupKey, 1, Integer::sum);
        }

        // Index pinned entries by lessonId
        Map<Long, List<TimetableEntry>> pinnedByLessonId = data.pinnedEntries().stream()
                .collect(Collectors.groupingBy(TimetableEntry::getLessonId));

        // Identify slots that can start or continue multi-period blocks cleanly
        Set<Long> slotsWithNextConsecutive = new HashSet<>();
        Set<Long> slotsWithPrevConsecutive = new HashSet<>();
        for (int sIdx = 1; sIdx < solverTimeSlots.size(); sIdx++) {
            SolverTimeSlot prev = solverTimeSlots.get(sIdx - 1);
            SolverTimeSlot curr = solverTimeSlots.get(sIdx);
            if (curr.isConsecutiveTeachingSlotAfter(prev)) {
                slotsWithNextConsecutive.add(prev.getId());
                slotsWithPrevConsecutive.add(curr.getId());
            }
        }
        List<SolverTimeSlot> blockStartSlots = solverTimeSlots.stream()
                .filter(s -> slotsWithNextConsecutive.contains(s.getId()))
                .toList();
        List<SolverTimeSlot> blockEndSlots = solverTimeSlots.stream()
                .filter(s -> slotsWithPrevConsecutive.contains(s.getId()))
                .toList();
        List<SolverTimeSlot> blockMidSlots = solverTimeSlots.stream()
                .filter(s -> slotsWithNextConsecutive.contains(s.getId()) && slotsWithPrevConsecutive.contains(s.getId()))
                .toList();

        // Place hardest-to-satisfy lessons first in Construction Heuristic: parallel groups -> double periods -> lab/combined -> regular
        List<Lesson> orderedLessons = new ArrayList<>(data.lessons());
        orderedLessons.sort(Comparator
                .comparingInt((Lesson l) -> {
                    if (data.lessonParallelGroupKeyMap().containsKey(l.getId())) return 0;
                    if (l.getBlockSize() != null && l.getBlockSize() >= 2) return 1;
                    int clsCount = data.lessonClassIdsMap().getOrDefault(l.getId(), Set.of()).size();
                    if (l.getRequiredRoomType() != null || l.getFixedRoomId() != null || clsCount > 1) return 2;
                    return 3;
                })
                .thenComparing(l -> data.lessonParallelGroupKeyMap().getOrDefault(l.getId(), ""))
                .thenComparing(Lesson::getId));

        List<LessonOccurrence> occurrences = new ArrayList<>();
        long nextOccurrenceId = 1L;
        int roomRoundRobinIdx = 0;
        for (Lesson lesson : orderedLessons) {
            SolverTeacher teacher = solverTeacherMap.get(lesson.getTeacherId());
            SolverSubject subject = solverSubjectMap.get(lesson.getSubjectId());
            Set<Long> classGroupIds = Collections.unmodifiableSet(
                    data.lessonClassIdsMap().getOrDefault(lesson.getId(), Set.of())
            );
            boolean taughtByClassTeacher = classGroupIds.stream().anyMatch(cid -> {
                ClassGroup cg = data.classGroupMap().get(cid);
                return cg != null && lesson.getTeacherId().equals(cg.getClassTeacherId());
            });

            String parallelGroupKey = data.lessonParallelGroupKeyMap().get(lesson.getId());
            int parallelCount = parallelGroupKey != null ? groupLessonCounts.getOrDefault(parallelGroupKey, 1) : 0;
            int requiredCap = data.lessonRequiredCapacityMap().getOrDefault(lesson.getId(), 0);

            List<SolverRoom> eligibleRooms = computeEligibleRooms(lesson, requiredCap, solverRooms, solverRoomById);
            SolverRoom initialRoom = eligibleRooms.isEmpty()
                    ? null
                    : eligibleRooms.get(Math.floorMod(roomRoundRobinIdx++, eligibleRooms.size()));

            int periods = lesson.getPeriodsPerWeek();
            short blockSize = lesson.getBlockSize() != null ? lesson.getBlockSize() : 1;
            int fullBlocks = blockSize >= 2 ? (periods / blockSize) : 0;
            int blockedLimit = fullBlocks * blockSize;

            List<TimetableEntry> lessonPinnedEntries = pinnedByLessonId.getOrDefault(lesson.getId(), List.of());

            for (int i = 0; i < periods; i++) {
                String blockGroupKey = null;
                int blockInnerIndex = 0;
                if (blockSize >= 2 && i < blockedLimit) {
                    blockGroupKey = lesson.getId() + ":" + (i / blockSize);
                    blockInnerIndex = i % blockSize;
                }

                List<SolverTimeSlot> eligibleSlots = solverTimeSlots;
                if (blockGroupKey != null) {
                    if (blockInnerIndex == 0 && !blockStartSlots.isEmpty()) {
                        eligibleSlots = blockStartSlots;
                    } else if (blockInnerIndex == blockSize - 1 && !blockEndSlots.isEmpty()) {
                        eligibleSlots = blockEndSlots;
                    } else if (blockInnerIndex > 0 && blockInnerIndex < blockSize - 1 && !blockMidSlots.isEmpty()) {
                        eligibleSlots = blockMidSlots;
                    }
                }

                boolean isPinned = false;
                SolverTimeSlot pinnedSlot = null;
                SolverRoom assignedRoom = initialRoom;
                if (i < lessonPinnedEntries.size()) {
                    TimetableEntry pe = lessonPinnedEntries.get(i);
                    SolverTimeSlot candidateSlot = solverTimeSlotById.get(pe.getTimeSlotId());
                    if (candidateSlot != null) {
                        isPinned = true;
                        pinnedSlot = candidateSlot;
                        eligibleSlots = List.of(candidateSlot);
                        if (pe.getRoomId() != null && solverRoomById.containsKey(pe.getRoomId())) {
                            assignedRoom = solverRoomById.get(pe.getRoomId());
                        }
                    }
                }
                List<SolverRoom> occEligibleRooms = (isPinned && assignedRoom != null)
                        ? List.of(assignedRoom)
                        : eligibleRooms;

                occurrences.add(LessonOccurrence.builder()
                        .id(nextOccurrenceId++)
                        .lessonId(lesson.getId())
                        .occurrenceIndex(i)
                        .teacher(teacher)
                        .subject(subject)
                        .classGroupIds(classGroupIds)
                        .maxPerDay(lesson.getMaxPerDay() != null ? lesson.getMaxPerDay() : 2)
                        .lessonGroupId(lesson.getLessonGroupId())
                        .parallelGroupKey(parallelGroupKey)
                        .parallelGroupLessonCount(parallelCount)
                        .blockSize(blockSize)
                        .blockGroupKey(blockGroupKey)
                        .blockInnerIndex(blockInnerIndex)
                        .requiredRoomType(lesson.getRequiredRoomType())
                        .fixedRoomId(lesson.getFixedRoomId())
                        .requiredCapacity(requiredCap)
                        .taughtByClassTeacher(taughtByClassTeacher)
                        .eligibleTimeSlots(eligibleSlots)
                        .eligibleRooms(occEligibleRooms)
                        .pinned(isPinned)
                        .timeSlot(pinnedSlot)
                        .room(assignedRoom)
                        .build());
            }
        }

        ConstraintWeightOverrides<HardSoftScore> weightOverrides = buildWeightOverrides(data.constraintConfigs());

        return TimetableSolution.builder()
                .teachers(new ArrayList<>(solverTeacherMap.values()))
                .classGroups(solverClassGroups)
                .subjects(new ArrayList<>(solverSubjectMap.values()))
                .timeSlots(solverTimeSlots)
                .rooms(solverRooms)
                .teacherAvailabilities(solverAvailabilities)
                .lessonOccurrences(occurrences)
                .constraintWeightOverrides(weightOverrides)
                .build();
    }

    private List<SolverRoom> computeEligibleRooms(
            Lesson lesson,
            int requiredCap,
            List<SolverRoom> solverRooms,
            Map<Long, SolverRoom> solverRoomById
    ) {
        if (lesson.getFixedRoomId() != null && solverRoomById.containsKey(lesson.getFixedRoomId())) {
            return List.of(solverRoomById.get(lesson.getFixedRoomId()));
        }
        if (solverRooms.isEmpty()) {
            return List.of();
        }
        List<SolverRoom> eligible = solverRooms.stream()
                .filter(r -> (lesson.getRequiredRoomType() == null || r.getType() == lesson.getRequiredRoomType())
                        && (requiredCap <= 0 || r.getCapacity() == null || r.getCapacity() >= requiredCap))
                .toList();
        return eligible.isEmpty() ? solverRooms : eligible;
    }

    private ConstraintWeightOverrides<HardSoftScore> buildWeightOverrides(List<ConstraintConfig> configs) {
        Map<String, HardSoftScore> overrides = new LinkedHashMap<>();
        overrides.put(ConstraintCodes.SUBJECT_MAX_PER_DAY,
                HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_SUBJECT_MAX_PER_DAY_WEIGHT));
        overrides.put(ConstraintCodes.HEAVY_SUBJECT_LAST_PERIOD,
                HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_HEAVY_SUBJECT_LAST_PERIOD_WEIGHT));
        overrides.put(ConstraintCodes.TEACHER_MINIMIZE_GAPS,
                HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_TEACHER_MINIMIZE_GAPS_WEIGHT));
        overrides.put(ConstraintCodes.TEACHER_BALANCE_LOAD,
                HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_TEACHER_BALANCE_LOAD_WEIGHT));
        overrides.put(ConstraintCodes.TEACHER_PREFERRED_SLOT,
                HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_TEACHER_PREFERRED_SLOT_WEIGHT));
        overrides.put(ConstraintCodes.CLASS_TEACHER_FIRST_PERIOD,
                HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_CLASS_TEACHER_FIRST_PERIOD_WEIGHT));
        overrides.put(ConstraintCodes.AVOID_SAME_SUBJECT_TWICE_DAY,
                HardSoftScore.ofSoft(ConstraintCodes.DEFAULT_AVOID_SAME_SUBJECT_TWICE_DAY_WEIGHT));

        if (configs != null) {
            for (ConstraintConfig cfg : configs) {
                if (!KNOWN_CONSTRAINT_CODES.contains(cfg.getConstraintCode())) {
                    continue;
                }
                if (Boolean.FALSE.equals(cfg.getEnabled())) {
                    overrides.put(cfg.getConstraintCode(), HardSoftScore.ZERO);
                } else {
                    int weight = Math.max(0, cfg.getWeight() != null ? cfg.getWeight() : 1);
                    HardSoftScore scoreWeight = Boolean.TRUE.equals(cfg.getIsHard())
                            ? HardSoftScore.ofHard(weight)
                            : HardSoftScore.ofSoft(weight);
                    overrides.put(cfg.getConstraintCode(), scoreWeight);
                }
            }
        }

        return ConstraintWeightOverrides.of(overrides);
    }

    private HeavySubjectMatcher buildHeavySubjectMatcher(List<ConstraintConfig> configs) {
        if (configs != null) {
            for (ConstraintConfig cfg : configs) {
                if (ConstraintCodes.HEAVY_SUBJECT_LAST_PERIOD.equals(cfg.getConstraintCode())
                        && cfg.getParams() != null && !cfg.getParams().isBlank()) {
                    try {
                        JsonNode node = objectMapper.readTree(cfg.getParams());
                        Set<String> codes = extractUpperSet(node.get("heavySubjectCodes"));
                        Set<String> keywords = extractLowerSet(node.get("heavySubjectKeywords"));
                        if (!codes.isEmpty() || !keywords.isEmpty()) {
                            return new HeavySubjectMatcher(codes, keywords);
                        }
                    } catch (Exception e) {
                        log.warn("Invalid JSON in constraint_config.params for {}: {}",
                                ConstraintCodes.HEAVY_SUBJECT_LAST_PERIOD, e.getMessage());
                    }
                }
            }
        }
        return new HeavySubjectMatcher(
                ConstraintCodes.DEFAULT_HEAVY_SUBJECT_CODES,
                ConstraintCodes.DEFAULT_HEAVY_SUBJECT_KEYWORDS
        );
    }

    private Set<String> extractUpperSet(JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return Set.of();
        }
        Set<String> set = new HashSet<>();
        for (JsonNode n : arrayNode) {
            if (n.isTextual()) {
                set.add(n.asText().trim().toUpperCase(Locale.ROOT));
            }
        }
        return set;
    }

    private Set<String> extractLowerSet(JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return Set.of();
        }
        Set<String> set = new HashSet<>();
        for (JsonNode n : arrayNode) {
            if (n.isTextual()) {
                set.add(n.asText().trim().toLowerCase(Locale.ROOT));
            }
        }
        return set;
    }

    private Long getRequiredSchoolId() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required: no school ID found in authentication");
        }
        return schoolId;
    }

    private record GradeSubjectKey(Long gradeId, Long subjectId) {}

    private record LoadedSchoolData(
            Term term,
            List<TimeSlot> teachingSlots,
            List<Room> rooms,
            List<Lesson> lessons,
            Map<Long, Set<Long>> lessonClassIdsMap,
            Map<Long, Integer> lessonRequiredCapacityMap,
            Map<Long, String> lessonParallelGroupKeyMap,
            Map<Long, Teacher> teacherMap,
            Map<Long, ClassGroup> classGroupMap,
            Map<Long, Subject> subjectMap,
            List<TeacherAvailability> availabilities,
            List<ConstraintConfig> constraintConfigs,
            List<TimetableEntry> pinnedEntries
    ) {}

    private record HeavySubjectMatcher(Set<String> codes, Set<String> keywords) {
        boolean isHeavy(Subject subject) {
            if (subject.getCode() != null && codes.contains(subject.getCode().trim().toUpperCase(Locale.ROOT))) {
                return true;
            }
            if (subject.getNameEn() != null) {
                String lowerName = subject.getNameEn().toLowerCase(Locale.ROOT);
                for (String kw : keywords) {
                    if (lowerName.contains(kw)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }
}
