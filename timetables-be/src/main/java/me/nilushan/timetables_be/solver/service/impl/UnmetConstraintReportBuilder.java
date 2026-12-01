package me.nilushan.timetables_be.solver.service.impl;

import ai.timefold.solver.core.api.score.ScoreExplanation;
import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.score.constraint.ConstraintMatch;
import ai.timefold.solver.core.api.score.constraint.ConstraintMatchTotal;
import ai.timefold.solver.core.api.solver.SolutionManager;
import ai.timefold.solver.core.api.solver.SolverFactory;
import ai.timefold.solver.core.config.solver.SolverConfig;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.solver.constraints.TimetableConstraintProvider;
import me.nilushan.timetables_be.solver.domain.*;
import me.nilushan.timetables_be.solver.dto.UnmetConstraintReport;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Generates a structured JSON report of all unmet hard constraints and involved lessons
 * whenever Timefold finishes with a non-feasible (hardScore < 0) solution.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UnmetConstraintReportBuilder {

    private final ObjectMapper objectMapper;

    public UnmetConstraintReport buildReport(TimetableSolution solvedSolution, Map<Long, SolverClassGroup> classGroupMap) {
        SolverFactory<TimetableSolution> factory = SolverFactory.create(new SolverConfig()
                .withSolutionClass(TimetableSolution.class)
                .withEntityClasses(LessonOccurrence.class)
                .withConstraintProviderClass(TimetableConstraintProvider.class));
        SolutionManager<TimetableSolution, HardSoftScore> solutionManager = SolutionManager.create(factory);

        ScoreExplanation<TimetableSolution, HardSoftScore> explanation = solutionManager.explain(solvedSolution);
        HardSoftScore score = explanation.getScore();

        List<UnmetConstraintReport.BrokenConstraint> broken = new ArrayList<>();
        List<LessonOccurrence> allOccurrences = solvedSolution.getLessonOccurrences();

        for (ConstraintMatchTotal<HardSoftScore> total : explanation.getConstraintMatchTotalMap().values()) {
            if (total.getScore().hardScore() >= 0) {
                continue;
            }
            String code = total.getConstraintRef().constraintName();
            Map<Long, LessonAccumulator> lessonMap = new LinkedHashMap<>();

            for (ConstraintMatch<HardSoftScore> match : total.getConstraintMatchSet()) {
                List<LessonOccurrence> matchedOccs = extractOccurrences(match, allOccurrences);
                for (LessonOccurrence occ : matchedOccs) {
                    if (occ.getLessonId() == null) {
                        continue;
                    }
                    LessonAccumulator acc = lessonMap.computeIfAbsent(occ.getLessonId(),
                            id -> new LessonAccumulator(occ, classGroupMap));
                    if (occ.getTimeSlot() != null) {
                        acc.slots.add(occ.getTimeSlot().toString());
                    }
                }
            }

            List<UnmetConstraintReport.InvolvedLesson> involvedLessons = lessonMap.values().stream()
                    .map(LessonAccumulator::toDto)
                    .toList();

            broken.add(new UnmetConstraintReport.BrokenConstraint(
                    code,
                    total.getScore().hardScore(),
                    total.getConstraintMatchCount(),
                    String.format("Constraint '%s' violated %d time(s) (impact %d hard)",
                            code, total.getConstraintMatchCount(), total.getScore().hardScore()),
                    involvedLessons
            ));
        }

        broken.sort(Comparator.comparingInt(UnmetConstraintReport.BrokenConstraint::hardScoreImpact));
        return new UnmetConstraintReport(score.hardScore(), score.softScore(), broken);
    }

    public String buildReportJson(TimetableSolution solvedSolution, Map<Long, SolverClassGroup> classGroupMap) {
        if (solvedSolution == null || solvedSolution.getScore() == null || solvedSolution.getScore().isFeasible()) {
            return null;
        }
        try {
            UnmetConstraintReport report = buildReport(solvedSolution, classGroupMap);
            return objectMapper.writeValueAsString(report);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize unmet constraint report: {}", e.getMessage());
            return null;
        }
    }

    private List<LessonOccurrence> extractOccurrences(ConstraintMatch<HardSoftScore> match, List<LessonOccurrence> allOccurrences) {
        List<LessonOccurrence> direct = new ArrayList<>();
        SolverTeacher indictedTeacher = null;
        Short indictedDay = null;
        String indictedGroupKey = null;

        for (Object obj : match.getIndictedObjectList()) {
            if (obj instanceof LessonOccurrence occ) {
                direct.add(occ);
            } else if (obj instanceof SolverTeacher t) {
                indictedTeacher = t;
            } else if (obj instanceof Short d) {
                indictedDay = d;
            } else if (obj instanceof String s) {
                indictedGroupKey = s;
            }
        }
        if (!direct.isEmpty()) {
            return direct;
        }

        // Resolve aggregated constraints (e.g. TEACHER_MAX_PERIODS_DAY, PARALLEL_GROUP_SYNC)
        if (indictedTeacher != null && indictedDay != null) {
            final SolverTeacher targetTeacher = indictedTeacher;
            final short targetDay = indictedDay;
            return allOccurrences.stream()
                    .filter(o -> targetTeacher.equals(o.getTeacher()) && o.getDayOfWeek() != null && o.getDayOfWeek() == targetDay)
                    .toList();
        }
        if (indictedGroupKey != null) {
            final String targetGroup = indictedGroupKey;
            return allOccurrences.stream()
                    .filter(o -> targetGroup.equals(o.getParallelGroupKey()))
                    .toList();
        }
        return List.of();
    }

    private static class LessonAccumulator {
        final Long lessonId;
        final String subjectCode;
        final String subjectName;
        final String teacherName;
        final List<String> classNames;
        final Set<String> slots = new LinkedHashSet<>();

        LessonAccumulator(LessonOccurrence occ, Map<Long, SolverClassGroup> classGroupMap) {
            this.lessonId = occ.getLessonId();
            this.subjectCode = occ.getSubject() != null ? occ.getSubject().getCode() : "";
            this.subjectName = occ.getSubject() != null ? occ.getSubject().getNameEn() : "";
            this.teacherName = occ.getTeacher() != null ? occ.getTeacher().getFullName() : "";
            this.classNames = occ.getClassGroupIds().stream()
                    .map(cid -> {
                        SolverClassGroup cg = classGroupMap != null ? classGroupMap.get(cid) : null;
                        return cg != null ? cg.getName() : "Class #" + cid;
                    })
                    .sorted()
                    .collect(Collectors.toList());
        }

        UnmetConstraintReport.InvolvedLesson toDto() {
            return new UnmetConstraintReport.InvolvedLesson(
                    lessonId, subjectCode, subjectName, teacherName, classNames, new ArrayList<>(slots)
            );
        }
    }
}
