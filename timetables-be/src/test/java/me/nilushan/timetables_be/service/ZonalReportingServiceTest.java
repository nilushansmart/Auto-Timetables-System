package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.zonal.ZonalComparisonResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalDashboardResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolAggregateResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolDetailResponse;
import me.nilushan.timetables_be.model.enums.UserRole;
import me.nilushan.timetables_be.repository.ZonalReportingRepository;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.service.impl.ZonalQueryCacheSupport;
import me.nilushan.timetables_be.service.impl.ZonalReportingServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ZonalReportingServiceTest {

    @Mock private ZonalReportingRepository reportingRepository;
    @Mock private AuditLogService auditLogService;

    private ZonalReportingServiceImpl reportingService;

    @BeforeEach
    void setUp() {
        ZonalQueryCacheSupport cacheSupport = new ZonalQueryCacheSupport(reportingRepository);
        reportingService = new ZonalReportingServiceImpl(cacheSupport, auditLogService);

        CustomUserDetails officer = CustomUserDetails.builder()
                .id(501L).schoolId(null).email("officer.west@moe.lk")
                .password("x").fullName("Western Zonal Officer").role(UserRole.ZONAL_OFFICER).active(true)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(officer, null, officer.getAuthorities()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void dashboardCompareAndCsvExport_aggregateAssignedSchoolsWithZeroPii() {
        var s1 = projection(1L, "C001", "Royal National College", "GOV_1AB", "Western", "Colombo", "Colombo",
                40L, 20L, "PUBLISHED", 22.5, 28, 1L, 0L, 5L);
        var s2 = projection(2L, "C002", "Piliyandala Central", "GOV_1AB", "Western", "Piliyandala", "Colombo",
                30L, 15L, "DRAFT", 18.0, 24, 3L, 2L, 1L);
        var s3 = projection(3L, "C003", "Homagama Primary", "GOV_TYPE3", "Western", "Piliyandala", "Colombo",
                12L, 6L, "NONE", 0.0, 0, 2L, 1L, 0L);

        when(reportingRepository.fetchAssignedSchoolSummaries(501L)).thenReturn(List.of(s1, s2, s3));

        ZonalDashboardResponse dash = reportingService.getDashboard();
        assertThat(dash.totalSchools()).isEqualTo(3);
        assertThat(dash.schoolsPublished()).isEqualTo(1);
        assertThat(dash.schoolsDraftOnly()).isEqualTo(1);
        assertThat(dash.schoolsNoTimetable()).isEqualTo(1);
        assertThat(dash.totalTeachers()).isEqualTo(82);
        assertThat(dash.totalClasses()).isEqualTo(41);
        assertThat(dash.maxTeacherLoad()).isEqualTo(28);
        assertThat(dash.totalTeachersWithNoLessons()).isEqualTo(6);
        assertThat(dash.totalSubjectCoverageGaps()).isEqualTo(3);
        assertThat(dash.totalSubstitutions()).isEqualTo(6);
        assertThat(dash.byZone()).hasSize(2);

        // Filtered school query & comparison by schoolType
        List<ZonalSchoolAggregateResponse> piliyandala = reportingService.getSchools("piliyandala", null, null, null, null);
        assertThat(piliyandala).extracting(ZonalSchoolAggregateResponse::schoolId).containsExactly(2L, 3L);

        ZonalComparisonResponse compare = reportingService.compareSchools("schoolType", null, "Colombo", null, null);
        assertThat(compare.groups()).hasSize(2);

        // Assigned school detail succeeds; unassigned school throws AccessDeniedException
        when(reportingRepository.fetchSubjectCoverageGaps(501L, 2L)).thenReturn(List.of(
                gap(2L, "PHY", "Physics"),
                gap(2L, "CHE", "Chemistry")
        ));
        ZonalSchoolDetailResponse detail = reportingService.getSchoolDetail(2L);
        assertThat(detail.subjectCoverageGaps()).extracting(ZonalSchoolDetailResponse.SubjectGapItem::subjectCode)
                .containsExactly("PHY", "CHE");

        assertThatThrownBy(() -> reportingService.getSchoolDetail(999L))
                .isInstanceOf(AccessDeniedException.class);

        // CSV export contains aggregate metrics and logs audit entry
        byte[] csvBytes = reportingService.exportSchoolsCsv("Piliyandala", null, null, null);
        String csv = new String(csvBytes, StandardCharsets.UTF_8);
        assertThat(csv).contains("schoolId,censusNo,schoolName,schoolType");
        assertThat(csv).contains("Piliyandala Central");
        assertThat(csv).doesNotContain("Royal National College");
        assertThat(csv).doesNotContain("staffNo");
        assertThat(csv).doesNotContain("phone");
        verify(auditLogService).log(isNull(), eq(501L), eq("ZONAL_REPORT_EXPORTED"), eq("zonal_report"), isNull(), any());
    }

    private ZonalReportingRepository.ZonalSchoolSummaryProjection projection(
            Long id, String census, String name, String type, String province, String zone, String district,
            Long teachers, Long classes, String status, Double avgLoad, Integer maxLoad,
            Long noLessons, Long gaps, Long subs) {
        return new ZonalReportingRepository.ZonalSchoolSummaryProjection() {
            @Override public Long getSchoolId() { return id; }
            @Override public String getCensusNo() { return census; }
            @Override public String getSchoolName() { return name; }
            @Override public String getSchoolType() { return type; }
            @Override public String getProvince() { return province; }
            @Override public String getZone() { return zone; }
            @Override public String getDistrict() { return district; }
            @Override public Boolean getActive() { return true; }
            @Override public Long getTeacherCount() { return teachers; }
            @Override public Long getClassCount() { return classes; }
            @Override public String getTimetableStatus() { return status; }
            @Override public Double getAvgTeacherLoad() { return avgLoad; }
            @Override public Integer getMaxTeacherLoad() { return maxLoad; }
            @Override public Long getTeachersNoLessonsCount() { return noLessons; }
            @Override public Long getSubjectCoverageGapCount() { return gaps; }
            @Override public Long getSubstitutionCount() { return subs; }
            @Override public Instant getLastActivityAt() { return Instant.now(); }
        };
    }

    private ZonalReportingRepository.SubjectGapProjection gap(Long schoolId, String code, String nameEn) {
        return new ZonalReportingRepository.SubjectGapProjection() {
            @Override public Long getSchoolId() { return schoolId; }
            @Override public String getSubjectCode() { return code; }
            @Override public String getSubjectNameEn() { return nameEn; }
        };
    }
}
