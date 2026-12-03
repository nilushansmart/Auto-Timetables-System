package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.zonal.ZonalComparisonResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalDashboardResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolAggregateResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolDetailResponse;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.ZonalReportingService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ZonalReportingServiceImpl implements ZonalReportingService {

    private final ZonalQueryCacheSupport queryCacheSupport;
    private final AuditLogService auditLogService;

    @Override
    public ZonalDashboardResponse getDashboard() {
        Long officerUserId = requireOfficerUserId();
        List<ZonalSchoolAggregateResponse> schools = queryCacheSupport.fetchAssignedSchools(officerUserId);

        long published = schools.stream().filter(s -> "PUBLISHED".equals(s.timetableStatus())).count();
        long draftOnly = schools.stream().filter(s -> "DRAFT".equals(s.timetableStatus())).count();
        long none = schools.stream().filter(s -> "NONE".equals(s.timetableStatus())).count();

        long totalTeachers = schools.stream().mapToLong(ZonalSchoolAggregateResponse::teacherCount).sum();
        long totalClasses = schools.stream().mapToLong(ZonalSchoolAggregateResponse::classCount).sum();
        double avgLoad = computeWeightedAvgLoad(schools);
        int maxLoad = schools.stream().mapToInt(ZonalSchoolAggregateResponse::maxTeacherLoad).max().orElse(0);
        long noLessons = schools.stream().mapToLong(ZonalSchoolAggregateResponse::teachersWithNoLessonsCount).sum();
        long coverageGaps = schools.stream().mapToLong(ZonalSchoolAggregateResponse::subjectCoverageGapCount).sum();
        long substitutions = schools.stream().mapToLong(ZonalSchoolAggregateResponse::substitutionCount).sum();
        OffsetDateTime latestActivity = schools.stream()
                .map(ZonalSchoolAggregateResponse::lastActivityAt)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);

        List<ZonalDashboardResponse.ZonalGroupSummary> byZone = groupSchools(schools, s -> safeKey(s.zone(), "Unspecified"));

        return new ZonalDashboardResponse(
                schools.size(),
                published,
                draftOnly,
                none,
                totalTeachers,
                totalClasses,
                avgLoad,
                maxLoad,
                noLessons,
                coverageGaps,
                substitutions,
                latestActivity,
                byZone,
                schools
        );
    }

    @Override
    public List<ZonalSchoolAggregateResponse> getSchools(
            String zone, String district, String province, String schoolType, String timetableStatus) {
        Long officerUserId = requireOfficerUserId();
        return filterSchools(
                queryCacheSupport.fetchAssignedSchools(officerUserId),
                zone, district, province, schoolType, timetableStatus
        );
    }

    @Override
    public ZonalSchoolDetailResponse getSchoolDetail(Long schoolId) {
        Long officerUserId = requireOfficerUserId();
        ZonalSchoolAggregateResponse summary = queryCacheSupport.fetchAssignedSchools(officerUserId).stream()
                .filter(s -> s.schoolId().equals(schoolId))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException(
                        "You do not have access to school " + schoolId + " or it does not exist"));

        List<ZonalSchoolDetailResponse.SubjectGapItem> gaps = queryCacheSupport.fetchSubjectGaps(officerUserId, schoolId);
        return new ZonalSchoolDetailResponse(summary, gaps);
    }

    @Override
    public ZonalComparisonResponse compareSchools(
            String groupBy, String zone, String district, String province, String schoolType) {
        Long officerUserId = requireOfficerUserId();
        String normalizedGroupBy = (groupBy == null || groupBy.isBlank()) ? "zone" : groupBy.trim().toLowerCase(Locale.ROOT);
        Function<ZonalSchoolAggregateResponse, String> classifier = switch (normalizedGroupBy) {
            case "zone" -> s -> safeKey(s.zone(), "Unspecified");
            case "district" -> s -> safeKey(s.district(), "Unspecified");
            case "province" -> s -> safeKey(s.province(), "Unspecified");
            case "schooltype", "school_type", "type" -> s -> safeKey(s.schoolType(), "UNKNOWN");
            default -> throw new BadRequestException(
                    "Invalid groupBy '" + groupBy + "'. Supported values: zone, district, province, schoolType");
        };

        List<ZonalSchoolAggregateResponse> filtered = filterSchools(
                queryCacheSupport.fetchAssignedSchools(officerUserId),
                zone, district, province, schoolType, null
        );
        List<ZonalDashboardResponse.ZonalGroupSummary> groups = groupSchools(filtered, classifier);

        return new ZonalComparisonResponse(
                normalizedGroupBy,
                trimOrNull(zone),
                trimOrNull(district),
                trimOrNull(province),
                trimOrNull(schoolType),
                groups,
                filtered
        );
    }

    @Override
    public byte[] exportSchoolsCsv(String zone, String district, String province, String schoolType) {
        Long officerUserId = requireOfficerUserId();
        List<ZonalSchoolAggregateResponse> rows = filterSchools(
                queryCacheSupport.fetchAssignedSchools(officerUserId),
                zone, district, province, schoolType, null
        );

        StringBuilder sb = new StringBuilder();
        sb.append(String.join(",",
                "schoolId", "censusNo", "schoolName", "schoolType", "province", "zone", "district",
                "active", "teacherCount", "classCount", "timetableStatus",
                "averageTeacherLoad", "maxTeacherLoad", "teachersWithNoLessonsCount",
                "subjectCoverageGapCount", "substitutionCount", "lastActivityAt"
        )).append('\n');

        for (ZonalSchoolAggregateResponse r : rows) {
            sb.append(formatCsvRow(Arrays.asList(
                    r.schoolId(),
                    r.censusNo(),
                    r.schoolName(),
                    r.schoolType(),
                    r.province(),
                    r.zone(),
                    r.district(),
                    r.active(),
                    r.teacherCount(),
                    r.classCount(),
                    r.timetableStatus(),
                    r.averageTeacherLoad(),
                    r.maxTeacherLoad(),
                    r.teachersWithNoLessonsCount(),
                    r.subjectCoverageGapCount(),
                    r.substitutionCount(),
                    r.lastActivityAt()
            ))).append('\n');
        }

        auditLogService.log(null, officerUserId, "ZONAL_REPORT_EXPORTED", "zonal_report", null, Map.of(
                "rowCount", rows.size(),
                "zone", safeKey(zone, "ALL"),
                "district", safeKey(district, "ALL")
        ));

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private List<ZonalSchoolAggregateResponse> filterSchools(
            List<ZonalSchoolAggregateResponse> schools,
            String zone, String district, String province, String schoolType, String timetableStatus) {
        return schools.stream()
                .filter(s -> matchesIgnoreCase(s.zone(), zone))
                .filter(s -> matchesIgnoreCase(s.district(), district))
                .filter(s -> matchesIgnoreCase(s.province(), province))
                .filter(s -> matchesIgnoreCase(s.schoolType(), schoolType))
                .filter(s -> matchesIgnoreCase(s.timetableStatus(), timetableStatus))
                .toList();
    }

    private List<ZonalDashboardResponse.ZonalGroupSummary> groupSchools(
            List<ZonalSchoolAggregateResponse> schools,
            Function<ZonalSchoolAggregateResponse, String> classifier) {
        Map<String, List<ZonalSchoolAggregateResponse>> grouped = schools.stream()
                .collect(Collectors.groupingBy(classifier, TreeMap::new, Collectors.toList()));

        List<ZonalDashboardResponse.ZonalGroupSummary> summaries = new ArrayList<>();
        for (Map.Entry<String, List<ZonalSchoolAggregateResponse>> entry : grouped.entrySet()) {
            List<ZonalSchoolAggregateResponse> list = entry.getValue();
            long pub = list.stream().filter(s -> "PUBLISHED".equals(s.timetableStatus())).count();
            long teachers = list.stream().mapToLong(ZonalSchoolAggregateResponse::teacherCount).sum();
            long classes = list.stream().mapToLong(ZonalSchoolAggregateResponse::classCount).sum();
            double avgLoad = computeWeightedAvgLoad(list);
            int maxLoad = list.stream().mapToInt(ZonalSchoolAggregateResponse::maxTeacherLoad).max().orElse(0);
            long noLessons = list.stream().mapToLong(ZonalSchoolAggregateResponse::teachersWithNoLessonsCount).sum();
            long gaps = list.stream().mapToLong(ZonalSchoolAggregateResponse::subjectCoverageGapCount).sum();
            long subs = list.stream().mapToLong(ZonalSchoolAggregateResponse::substitutionCount).sum();

            summaries.add(new ZonalDashboardResponse.ZonalGroupSummary(
                    entry.getKey(),
                    list.size(),
                    pub,
                    teachers,
                    classes,
                    avgLoad,
                    maxLoad,
                    noLessons,
                    gaps,
                    subs
            ));
        }
        return summaries;
    }

    private static double computeWeightedAvgLoad(List<ZonalSchoolAggregateResponse> schools) {
        long activeTeachersTotal = schools.stream()
                .filter(s -> s.averageTeacherLoad() > 0 || !"NONE".equals(s.timetableStatus()))
                .mapToLong(ZonalSchoolAggregateResponse::teacherCount)
                .sum();
        if (activeTeachersTotal == 0) {
            return 0.0;
        }
        double weightedSum = schools.stream()
                .mapToDouble(s -> s.averageTeacherLoad() * s.teacherCount())
                .sum();
        return Math.round((weightedSum / activeTeachersTotal) * 100.0) / 100.0;
    }

    private static boolean matchesIgnoreCase(String actual, String filter) {
        if (filter == null || filter.isBlank()) {
            return true;
        }
        return actual != null && actual.trim().equalsIgnoreCase(filter.trim());
    }

    private static String safeKey(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static String trimOrNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static Long requireOfficerUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getId();
        }
        throw new UnauthorizedException("Authenticated zonal officer required");
    }

    private static String formatCsvRow(List<?> values) {
        return values.stream()
                .map(ZonalReportingServiceImpl::escapeCsvValue)
                .collect(Collectors.joining(","));
    }

    private static String escapeCsvValue(Object value) {
        if (value == null) return "";
        String str = value.toString();
        if (str.contains(",") || str.contains("\"") || str.contains("\n") || str.contains("\r")) {
            return "\"" + str.replace("\"", "\"\"") + "\"";
        }
        return str;
    }
}
