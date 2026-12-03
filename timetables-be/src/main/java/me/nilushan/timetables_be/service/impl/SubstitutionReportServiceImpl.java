package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.substitution.SubstitutionFairnessReportResponse;
import me.nilushan.timetables_be.dto.substitution.TeacherAbsenceFrequencyItem;
import me.nilushan.timetables_be.dto.substitution.TeacherMonthlySubstitutionReportItem;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.SubstitutionOutcome;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.SubstitutionReportService;
import me.nilushan.timetables_be.service.SubstitutionService;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SubstitutionReportServiceImpl implements SubstitutionReportService {

    private final TeacherRepository teacherRepository;
    private final TeacherAbsenceRepository absenceRepository;
    private final SubstitutionRepository substitutionRepository;
    private final TimetableVersionRepository versionRepository;
    private final TimetableEntryRepository entryRepository;
    private final LessonRepository lessonRepository;
    private final SubstitutionService substitutionService;

    @Override
    @Transactional(readOnly = true)
    public List<TeacherMonthlySubstitutionReportItem> getMonthlyReport(Integer year, Integer month) {
        Long schoolId = requireSchoolId();
        YearMonth ym = (year != null && month != null)
                ? YearMonth.of(year, month)
                : YearMonth.now();
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();

        List<Teacher> activeTeachers = teacherRepository.findBySchoolIdAndActiveTrueOrderByFullNameAsc(schoolId);
        List<TeacherAbsence> absences = absenceRepository
                .findBySchoolIdAndAbsentDateBetweenOrderByAbsentDateDescTeacherIdAsc(schoolId, from, to);
        Map<Long, LocalDate> dateByAbsenceId = absences.stream()
                .collect(Collectors.toMap(TeacherAbsence::getId, TeacherAbsence::getAbsentDate));

        List<Substitution> subs = substitutionRepository.findBySchoolIdAndAbsentDateBetween(schoolId, from, to);

        Map<Long, Integer> countByTeacher = new HashMap<>();
        Map<Long, Set<LocalDate>> datesByTeacher = new HashMap<>();
        for (Substitution sub : subs) {
            if (sub.getOutcome() != SubstitutionOutcome.ASSIGNED || sub.getSubstituteTeacherId() == null) {
                continue;
            }
            Long tId = sub.getSubstituteTeacherId();
            countByTeacher.merge(tId, 1, Integer::sum);
            LocalDate d = dateByAbsenceId.get(sub.getAbsenceId());
            if (d != null) {
                datesByTeacher.computeIfAbsent(tId, k -> new HashSet<>()).add(d);
            }
        }

        return activeTeachers.stream()
                .map(t -> new TeacherMonthlySubstitutionReportItem(
                        t.getId(),
                        t.getStaffNo(),
                        t.getFullName(),
                        t.getShortCode(),
                        countByTeacher.getOrDefault(t.getId(), 0),
                        datesByTeacher.getOrDefault(t.getId(), Set.of()).size()
                ))
                .sorted(Comparator.comparingInt(TeacherMonthlySubstitutionReportItem::substitutionsCount).reversed()
                        .thenComparing(TeacherMonthlySubstitutionReportItem::fullName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public SubstitutionFairnessReportResponse getFairnessReport(LocalDate from, LocalDate to) {
        Long schoolId = requireSchoolId();
        LocalDate effectiveTo = to != null ? to : LocalDate.now();
        LocalDate effectiveFrom = from != null ? from : effectiveTo.minusDays(30);
        if (effectiveTo.isBefore(effectiveFrom)) {
            throw new BadRequestException("'to' date cannot be before 'from' date");
        }

        List<Teacher> activeTeachers = teacherRepository.findBySchoolIdAndActiveTrueOrderByFullNameAsc(schoolId);
        List<Substitution> subs = substitutionRepository.findBySchoolIdAndAbsentDateBetween(schoolId, effectiveFrom, effectiveTo);

        Map<Long, Integer> subCountByTeacher = new HashMap<>();
        long totalSubs = 0;
        for (Substitution sub : subs) {
            if (sub.getOutcome() == SubstitutionOutcome.ASSIGNED && sub.getSubstituteTeacherId() != null) {
                subCountByTeacher.merge(sub.getSubstituteTeacherId(), 1, Integer::sum);
                totalSubs++;
            }
        }

        Map<Long, Integer> weeklyLoadByTeacher = computePublishedWeeklyLoadByTeacher(schoolId);
        double average = activeTeachers.isEmpty() ? 0.0 : (double) totalSubs / activeTeachers.size();
        double roundedAvg = Math.round(average * 100.0) / 100.0;

        List<SubstitutionFairnessReportResponse.TeacherFairnessRow> rows = activeTeachers.stream()
                .map(t -> {
                    int count = subCountByTeacher.getOrDefault(t.getId(), 0);
                    double delta = Math.round((count - average) * 100.0) / 100.0;
                    return new SubstitutionFairnessReportResponse.TeacherFairnessRow(
                            t.getId(),
                            t.getStaffNo(),
                            t.getFullName(),
                            t.getShortCode(),
                            count,
                            weeklyLoadByTeacher.getOrDefault(t.getId(), 0),
                            delta
                    );
                })
                .sorted(Comparator.comparingInt(SubstitutionFairnessReportResponse.TeacherFairnessRow::substitutionsCount).reversed()
                        .thenComparing(SubstitutionFairnessReportResponse.TeacherFairnessRow::fullName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        return new SubstitutionFairnessReportResponse(
                effectiveFrom,
                effectiveTo,
                totalSubs,
                roundedAvg,
                rows
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<TeacherAbsenceFrequencyItem> getAbsenceFrequencyReport(LocalDate from, LocalDate to) {
        Long schoolId = requireSchoolId();
        LocalDate effectiveTo = to != null ? to : LocalDate.now();
        LocalDate effectiveFrom = from != null ? from : effectiveTo.minusDays(30);
        if (effectiveTo.isBefore(effectiveFrom)) {
            throw new BadRequestException("'to' date cannot be before 'from' date");
        }

        Map<Long, Teacher> teachersById = teacherRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                .stream().collect(Collectors.toMap(Teacher::getId, Function.identity()));

        List<TeacherAbsence> absences = absenceRepository
                .findBySchoolIdAndAbsentDateBetweenOrderByAbsentDateDescTeacherIdAsc(schoolId, effectiveFrom, effectiveTo);

        Map<Long, List<TeacherAbsence>> absencesByTeacher = absences.stream()
                .collect(Collectors.groupingBy(TeacherAbsence::getTeacherId));

        List<TeacherAbsenceFrequencyItem> result = new ArrayList<>();
        for (Map.Entry<Long, List<TeacherAbsence>> entry : absencesByTeacher.entrySet()) {
            Long teacherId = entry.getKey();
            Teacher t = teachersById.get(teacherId);
            int fullDays = 0;
            int partialDays = 0;
            int coveredLessons = 0;
            int uncoveredLessons = 0;

            for (TeacherAbsence abs : entry.getValue()) {
                if (Boolean.TRUE.equals(abs.getFullDay())) {
                    fullDays++;
                } else {
                    partialDays++;
                }
                var affected = substitutionService.getAffectedEntries(abs.getId());
                int cov = (int) affected.stream().filter(a -> a.substitution() != null).count();
                coveredLessons += cov;
                uncoveredLessons += (affected.size() - cov);
            }

            result.add(new TeacherAbsenceFrequencyItem(
                    teacherId,
                    t != null ? t.getStaffNo() : null,
                    t != null ? t.getFullName() : "Teacher#" + teacherId,
                    t != null ? t.getShortCode() : null,
                    entry.getValue().size(),
                    fullDays,
                    partialDays,
                    coveredLessons,
                    uncoveredLessons
            ));
        }

        result.sort(Comparator.comparingInt(TeacherAbsenceFrequencyItem::totalAbsentDays).reversed()
                .thenComparing(TeacherAbsenceFrequencyItem::fullName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private Map<Long, Integer> computePublishedWeeklyLoadByTeacher(Long schoolId) {
        Optional<TimetableVersion> latestPublished = versionRepository.findBySchoolId(schoolId, Pageable.unpaged())
                .getContent().stream()
                .filter(v -> v.getStatus() == VersionStatus.PUBLISHED)
                .max(Comparator.comparing(
                        v -> v.getPublishedAt() != null ? v.getPublishedAt() : v.getCreatedAt(),
                        Comparator.nullsFirst(Comparator.naturalOrder())
                ));
        if (latestPublished.isEmpty()) {
            return Map.of();
        }
        Map<Long, Lesson> lessonsById = lessonRepository.findBySchoolId(schoolId, Pageable.unpaged()).getContent()
                .stream().collect(Collectors.toMap(Lesson::getId, Function.identity()));
        Map<Long, Integer> load = new HashMap<>();
        for (TimetableEntry te : entryRepository.findByVersionId(latestPublished.get().getId())) {
            Lesson lesson = lessonsById.get(te.getLessonId());
            if (lesson != null) {
                load.merge(lesson.getTeacherId(), 1, Integer::sum);
            }
        }
        return load;
    }

    private static Long requireSchoolId() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required");
        }
        return schoolId;
    }
}
