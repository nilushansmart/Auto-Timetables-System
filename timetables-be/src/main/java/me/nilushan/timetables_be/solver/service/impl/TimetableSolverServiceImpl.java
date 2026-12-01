package me.nilushan.timetables_be.solver.service.impl;

import ai.timefold.solver.core.api.domain.solution.ConstraintWeightOverrides;
import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.solver.Solver;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.core.config.solver.termination.TerminationConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.SlotType;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.solver.config.SolverProperties;
import me.nilushan.timetables_be.solver.constraints.ConstraintCodes;
import me.nilushan.timetables_be.solver.constraints.TimetableConstraintProvider;
import me.nilushan.timetables_be.solver.domain.*;
import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;
import me.nilushan.timetables_be.solver.dto.PreSolveIssue;
import me.nilushan.timetables_be.solver.dto.PreSolveValidationException;
import me.nilushan.timetables_be.solver.dto.SolveResultResponse;
import me.nilushan.timetables_be.solver.service.PreSolveValidator;
import me.nilushan.timetables_be.solver.service.TimetableSolverService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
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
            ConstraintCodes.SUBJECT_MAX_PER_DAY,
            ConstraintCodes.HEAVY_SUBJECT_LAST_PERIOD,
            ConstraintCodes.TEACHER_MINIMIZE_GAPS,
            ConstraintCodes.TEACHER_BALANCE_LOAD
    );

    private final TermRepository termRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final LessonRepository lessonRepository;
    private final LessonClassRepository lessonClassRepository;
    private final TeacherRepository teacherRepository;
    private final TeacherAvailabilityRepository teacherAvailabilityRepository;
    private final SubjectRepository subjectRepository;
    private final ClassGroupRepository classGroupRepository;
    private final ConstraintConfigRepository constraintConfigRepository;
    private final TimetableVersionRepository timetableVersionRepository;
    private final TimetableEntryRepository timetableEntryRepository;
    private final PreSolveValidator preSolveValidator;
    private final SolverProperties solverProperties;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;

    @Override
    public PreSolveCheckResult checkDataForTerm(Long termId) {
        Long schoolId = getRequiredSchoolId();
        LoadedSchoolData data = loadSchoolDataInReadTx(schoolId, termId);
        return preSolveValidator.validate(
                data.teachingSlots(),
                data.lessons(),
                data.lessonClassIdsMap(),
                data.teacherMap(),
                data.classGroupMap(),
                data.subjectMap(),
                data.availabilities()
        );
    }

    @Override
    public SolveResultResponse solveForTerm(Long termId, Integer timeLimitSeconds) {
        Long schoolId = getRequiredSchoolId();
        Long currentUserId = getCurrentUserId();

        int effectiveLimitSec = timeLimitSeconds != null ? timeLimitSeconds : solverProperties.getTimeLimitSeconds();
        if (effectiveLimitSec < 1 || effectiveLimitSec > 600) {
            throw new BadRequestException("timeLimitSeconds must be between 1 and 600");
        }

        // 1. Load data in a short read-only transaction (RLS active) so no DB connection is held while solving
        LoadedSchoolData data = loadSchoolDataInReadTx(schoolId, termId);

        // 2. Run pre-solve validation (FR-6.6)
        PreSolveCheckResult checkResult = preSolveValidator.validate(
                data.teachingSlots(),
                data.lessons(),
                data.lessonClassIdsMap(),
                data.teacherMap(),
                data.classGroupMap(),
                data.subjectMap(),
                data.availabilities()
        );
        if (!checkResult.valid()) {
            throw new PreSolveValidationException(checkResult.errors());
        }

        // 3. Build Timefold planning problem
        TimetableSolution problem = buildPlanningProblem(data);
        log.info("Starting Timefold solve for schoolId={}, termId={}, occurrences={}, slots={}, limit={}s",
                schoolId, termId, problem.getLessonOccurrences().size(), problem.getTimeSlots().size(), effectiveLimitSec);

        // 4. Configure and run Timefold Solver
        SolverConfig solverConfig = new SolverConfig()
                .withSolutionClass(TimetableSolution.class)
                .withEntityClasses(LessonOccurrence.class)
                .withConstraintProviderClass(TimetableConstraintProvider.class)
                .withTerminationConfig(buildTerminationConfig(effectiveLimitSec));

        SolverFactory<TimetableSolution> solverFactory = SolverFactory.create(solverConfig);
        Solver<TimetableSolution> solver = solverFactory.buildSolver();

        long startNanos = System.nanoTime();
        TimetableSolution solved = solver.solve(problem);
        long solveTimeMs = (System.nanoTime() - startNanos) / 1_000_000L;

        HardSoftScore score = solved.getScore() != null ? solved.getScore() : HardSoftScore.ZERO;
        log.info("Finished Timefold solve for schoolId={}, termId={} in {}ms with score={}",
                schoolId, termId, solveTimeMs, score);

        // 5. Persist result as a new DRAFT TimetableVersion in a dedicated write transaction (RLS active)
        List<PreSolveIssue> warnings = new ArrayList<>(checkResult.warnings());
        PersistedVersion persisted = saveSolvedTimetableInWriteTx(
                schoolId, currentUserId, data.term(), solved, score, warnings
        );

        String message = score.isFeasible()
                ? String.format("Timetable generated cleanly with 0 hard violations and soft score %d in %.2fs.",
                        score.softScore(), solveTimeMs / 1000.0)
                : String.format("Timetable generated with %d hard constraint violation(s) and soft score %d in %.2fs.",
                        -score.hardScore(), score.softScore(), solveTimeMs / 1000.0);

        return new SolveResultResponse(
                persisted.version().getId(),
                data.term().getId(),
                persisted.version().getName(),
                persisted.version().getStatus(),
                score.hardScore(),
                score.softScore(),
                score.isFeasible(),
                solveTimeMs,
                persisted.entriesCreated(),
                message,
                warnings
        );
    }

    private TerminationConfig buildTerminationConfig(int effectiveLimitSec) {
        TerminationConfig termination = new TerminationConfig()
                .withSpentLimit(Duration.ofSeconds(effectiveLimitSec));
        int unimprovedLimit = solverProperties.getUnimprovedTimeLimitSeconds();
        if (unimprovedLimit > 0 && unimprovedLimit < effectiveLimitSec) {
            termination.withUnimprovedSpentLimit(Duration.ofSeconds(unimprovedLimit));
        }
        return termination;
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

            List<Lesson> lessons = lessonRepository.findBySchoolIdAndAcademicYearId(schoolId, term.getAcademicYearId());

            Map<Long, Set<Long>> lessonClassIdsMap = new HashMap<>();
            for (Lesson lesson : lessons) {
                Set<Long> classIds = lessonClassRepository.findByIdLessonId(lesson.getId()).stream()
                        .map(lc -> lc.getId().getClassGroupId())
                        .collect(Collectors.toCollection(LinkedHashSet::new));
                lessonClassIdsMap.put(lesson.getId(), classIds);
            }

            List<Teacher> teachers = teacherRepository.findBySchoolId(schoolId, org.springframework.data.domain.Pageable.unpaged()).getContent();
            Map<Long, Teacher> teacherMap = teachers.stream()
                    .collect(Collectors.toMap(Teacher::getId, Function.identity()));

            List<ClassGroup> classGroups = classGroupRepository.findBySchoolIdAndAcademicYearId(schoolId, term.getAcademicYearId());
            Map<Long, ClassGroup> classGroupMap = classGroups.stream()
                    .collect(Collectors.toMap(ClassGroup::getId, Function.identity()));

            List<Subject> subjects = subjectRepository.findBySchoolIdOrderByCodeAsc(schoolId);
            Map<Long, Subject> subjectMap = subjects.stream()
                    .collect(Collectors.toMap(Subject::getId, Function.identity()));

            List<TeacherAvailability> availabilities = new ArrayList<>();
            for (Teacher t : teachers) {
                availabilities.addAll(teacherAvailabilityRepository.findByIdTeacherId(t.getId()));
            }

            List<ConstraintConfig> constraintConfigs = constraintConfigRepository.findBySchoolId(schoolId);

            return new LoadedSchoolData(
                    term,
                    teachingSlots,
                    lessons,
                    lessonClassIdsMap,
                    teacherMap,
                    classGroupMap,
                    subjectMap,
                    availabilities,
                    constraintConfigs
            );
        });
    }

    private TimetableSolution buildPlanningProblem(LoadedSchoolData data) {
        // Compute last TEACHING period per day and contiguous teaching slot index per day
        Map<Short, List<TimeSlot>> slotsByDay = data.teachingSlots().stream()
                .collect(Collectors.groupingBy(TimeSlot::getDayOfWeek));

        List<SolverTimeSlot> solverTimeSlots = new ArrayList<>(data.teachingSlots().size());
        for (Map.Entry<Short, List<TimeSlot>> dayEntry : slotsByDay.entrySet()) {
            List<TimeSlot> daySlots = dayEntry.getValue().stream()
                    .sorted(Comparator.comparing(TimeSlot::getPeriodNo))
                    .toList();
            int size = daySlots.size();
            for (int idx = 0; idx < size; idx++) {
                TimeSlot ts = daySlots.get(idx);
                solverTimeSlots.add(SolverTimeSlot.builder()
                        .id(ts.getId())
                        .dayOfWeek(ts.getDayOfWeek())
                        .periodNo(ts.getPeriodNo())
                        .lastPeriodOfDay(idx == size - 1)
                        .teachingPeriodIndexOnDay(idx)
                        .build());
            }
        }
        solverTimeSlots.sort(Comparator.comparing(SolverTimeSlot::getDayOfWeek)
                .thenComparing(SolverTimeSlot::getPeriodNo));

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

        // Build one LessonOccurrence per required weekly period of each Lesson
        List<LessonOccurrence> occurrences = new ArrayList<>();
        long nextOccurrenceId = 1L;
        for (Lesson lesson : data.lessons()) {
            SolverTeacher teacher = solverTeacherMap.get(lesson.getTeacherId());
            SolverSubject subject = solverSubjectMap.get(lesson.getSubjectId());
            Set<Long> classGroupIds = Collections.unmodifiableSet(
                    data.lessonClassIdsMap().getOrDefault(lesson.getId(), Set.of())
            );
            int periods = lesson.getPeriodsPerWeek();
            for (int i = 0; i < periods; i++) {
                occurrences.add(LessonOccurrence.builder()
                        .id(nextOccurrenceId++)
                        .lessonId(lesson.getId())
                        .occurrenceIndex(i)
                        .teacher(teacher)
                        .subject(subject)
                        .classGroupIds(classGroupIds)
                        .maxPerDay(lesson.getMaxPerDay() != null ? lesson.getMaxPerDay() : 2)
                        .lessonGroupId(lesson.getLessonGroupId())
                        .blockSize(lesson.getBlockSize() != null ? lesson.getBlockSize() : 1)
                        .requiredRoomType(lesson.getRequiredRoomType())
                        .fixedRoomId(lesson.getFixedRoomId())
                        .pinned(false)
                        .build());
            }
        }

        ConstraintWeightOverrides<HardSoftScore> weightOverrides = buildWeightOverrides(data.constraintConfigs());

        return TimetableSolution.builder()
                .teachers(new ArrayList<>(solverTeacherMap.values()))
                .classGroups(solverClassGroups)
                .subjects(new ArrayList<>(solverSubjectMap.values()))
                .timeSlots(solverTimeSlots)
                .teacherAvailabilities(solverAvailabilities)
                .lessonOccurrences(occurrences)
                .constraintWeightOverrides(weightOverrides)
                .build();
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

    private PersistedVersion saveSolvedTimetableInWriteTx(
            Long schoolId,
            Long createdByUserId,
            Term term,
            TimetableSolution solved,
            HardSoftScore score,
            List<PreSolveIssue> warnings
    ) {
        TransactionTemplate writeTx = new TransactionTemplate(transactionManager);
        return writeTx.execute(status -> {
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
            String versionName = String.format("Auto-Solved Term %d (%s)", term.getTermNo(), timestamp);

            TimetableVersion version = TimetableVersion.builder()
                    .schoolId(schoolId)
                    .termId(term.getId())
                    .name(versionName)
                    .status(VersionStatus.DRAFT)
                    .hardScore(score.hardScore())
                    .softScore(score.softScore())
                    .createdBy(createdByUserId)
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
                entries.add(TimetableEntry.builder()
                        .schoolId(schoolId)
                        .versionId(savedVersion.getId())
                        .lessonId(occ.getLessonId())
                        .timeSlotId(occ.getTimeSlot().getId())
                        .roomId(occ.getFixedRoomId())
                        .isPinned(false)
                        .build());
            }

            if (unassignedCount > 0) {
                warnings.add(new PreSolveIssue("UNASSIGNED_OCCURRENCES",
                        unassignedCount + " lesson occurrence(s) could not be assigned a slot."));
            }
            if (skippedDuplicates > 0) {
                warnings.add(new PreSolveIssue("DUPLICATE_LESSON_SLOTS_SKIPPED",
                        skippedDuplicates + " duplicate lesson-slot occurrence(s) were skipped because the problem was infeasible."));
            }

            timetableEntryRepository.saveAll(entries);
            return new PersistedVersion(savedVersion, entries.size());
        });
    }

    private Long getRequiredSchoolId() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required: no school ID found in authentication");
        }
        return schoolId;
    }

    private Long getCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getId();
        }
        return null;
    }

    private record LoadedSchoolData(
            Term term,
            List<TimeSlot> teachingSlots,
            List<Lesson> lessons,
            Map<Long, Set<Long>> lessonClassIdsMap,
            Map<Long, Teacher> teacherMap,
            Map<Long, ClassGroup> classGroupMap,
            Map<Long, Subject> subjectMap,
            List<TeacherAvailability> availabilities,
            List<ConstraintConfig> constraintConfigs
    ) {}

    private record PersistedVersion(TimetableVersion version, int entriesCreated) {}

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
