package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.substitution.AffectedEntryResponse;
import me.nilushan.timetables_be.dto.substitution.SubstitutionFairnessReportResponse;
import me.nilushan.timetables_be.dto.substitution.SubstitutionSummaryResponse;
import me.nilushan.timetables_be.dto.substitution.TeacherAbsenceFrequencyItem;
import me.nilushan.timetables_be.dto.substitution.TeacherMonthlySubstitutionReportItem;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.SubstitutionOutcome;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.impl.SubstitutionReportServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubstitutionReportServiceTest {

    @Mock private TeacherRepository teacherRepository;
    @Mock private TeacherAbsenceRepository absenceRepository;
    @Mock private SubstitutionRepository substitutionRepository;
    @Mock private TimetableVersionRepository versionRepository;
    @Mock private TimetableEntryRepository entryRepository;
    @Mock private LessonRepository lessonRepository;
    @Mock private SubstitutionService substitutionService;

    private SubstitutionReportServiceImpl reportService;

    @BeforeEach
    void setUp() {
        reportService = new SubstitutionReportServiceImpl(
                teacherRepository, absenceRepository, substitutionRepository,
                versionRepository, entryRepository, lessonRepository, substitutionService
        );
        TenantContext.setSchoolId(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void monthlyFairnessAndAbsenceReports_aggregateCountsAccurately() {
        Teacher t1 = Teacher.builder().id(1L).schoolId(1L).staffNo("S1").fullName("Teacher One").shortCode("T1").active(true).build();
        Teacher t2 = Teacher.builder().id(2L).schoolId(1L).staffNo("S2").fullName("Teacher Two").shortCode("T2").active(true).build();

        LocalDate d1 = LocalDate.of(2026, 12, 8);
        LocalDate d2 = LocalDate.of(2026, 12, 9);
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 31);

        TeacherAbsence abs1 = TeacherAbsence.builder().id(10L).schoolId(1L).teacherId(1L).absentDate(d1).fullDay(true).build();
        TeacherAbsence abs2 = TeacherAbsence.builder().id(11L).schoolId(1L).teacherId(1L).absentDate(d2).fullDay(false).build();

        Substitution subA = Substitution.builder().id(51L).schoolId(1L).absenceId(10L).timetableEntryId(100L)
                .outcome(SubstitutionOutcome.ASSIGNED).substituteTeacherId(2L).build();
        Substitution subB = Substitution.builder().id(52L).schoolId(1L).absenceId(10L).timetableEntryId(101L)
                .outcome(SubstitutionOutcome.ASSIGNED).substituteTeacherId(2L).build();
        Substitution subC = Substitution.builder().id(53L).schoolId(1L).absenceId(11L).timetableEntryId(102L)
                .outcome(SubstitutionOutcome.ASSIGNED).substituteTeacherId(2L).build();

        when(teacherRepository.findBySchoolIdAndActiveTrueOrderByFullNameAsc(1L)).thenReturn(List.of(t1, t2));
        when(absenceRepository.findBySchoolIdAndAbsentDateBetweenOrderByAbsentDateDescTeacherIdAsc(1L, from, to))
                .thenReturn(List.of(abs1, abs2));
        when(substitutionRepository.findBySchoolIdAndAbsentDateBetween(1L, from, to))
                .thenReturn(List.of(subA, subB, subC));

        List<TeacherMonthlySubstitutionReportItem> monthly = reportService.getMonthlyReport(2026, 12);
        assertThat(monthly).hasSize(2);
        assertThat(monthly.get(0).teacherId()).isEqualTo(2L);
        assertThat(monthly.get(0).substitutionsCount()).isEqualTo(3);
        assertThat(monthly.get(0).distinctDaysCovered()).isEqualTo(2);

        when(versionRepository.findBySchoolId(1L, Pageable.unpaged()))
                .thenReturn(new PageImpl<>(List.of(TimetableVersion.builder().id(9L).schoolId(1L).status(VersionStatus.PUBLISHED).build())));
        when(lessonRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of()));
        when(entryRepository.findByVersionId(9L)).thenReturn(List.of());

        SubstitutionFairnessReportResponse fairness = reportService.getFairnessReport(from, to);
        assertThat(fairness.totalSubstitutions()).isEqualTo(3);
        assertThat(fairness.averagePerTeacher()).isEqualTo(1.5);
        assertThat(fairness.teachers().get(0).deltaFromAverage()).isEqualTo(1.5);
        assertThat(fairness.teachers().get(1).deltaFromAverage()).isEqualTo(-1.5);

        when(teacherRepository.findBySchoolId(1L, Pageable.unpaged())).thenReturn(new PageImpl<>(List.of(t1, t2)));
        AffectedEntryResponse covered = new AffectedEntryResponse(
                100L, 9L, 1L, 1L, (short) 2, (short) 1, LocalTime.NOON, LocalTime.NOON,
                1L, "MATH", "Math", null, null, List.of("8A"), null, null,
                new SubstitutionSummaryResponse(51L, 10L, 100L, SubstitutionOutcome.ASSIGNED, 2L, "Teacher Two", "T2", null, null, 1L, null)
        );
        AffectedEntryResponse uncovered = new AffectedEntryResponse(
                101L, 9L, 1L, 2L, (short) 2, (short) 2, LocalTime.NOON, LocalTime.NOON,
                1L, "MATH", "Math", null, null, List.of("8A"), null, null, null
        );
        when(substitutionService.getAffectedEntries(10L)).thenReturn(List.of(covered, uncovered));
        when(substitutionService.getAffectedEntries(11L)).thenReturn(List.of());

        List<TeacherAbsenceFrequencyItem> absFreq = reportService.getAbsenceFrequencyReport(from, to);
        assertThat(absFreq).hasSize(1);
        assertThat(absFreq.get(0).totalAbsentDays()).isEqualTo(2);
        assertThat(absFreq.get(0).fullDayAbsences()).isEqualTo(1);
        assertThat(absFreq.get(0).partialDayAbsences()).isEqualTo(1);
        assertThat(absFreq.get(0).coveredLessonsCount()).isEqualTo(1);
        assertThat(absFreq.get(0).uncoveredLessonsCount()).isEqualTo(1);
    }
}
