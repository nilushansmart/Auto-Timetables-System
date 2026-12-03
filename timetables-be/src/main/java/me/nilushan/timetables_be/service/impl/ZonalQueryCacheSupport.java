package me.nilushan.timetables_be.service.impl;

import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.config.CacheConfig;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolAggregateResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolDetailResponse;
import me.nilushan.timetables_be.repository.ZonalReportingRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Component
@RequiredArgsConstructor
public class ZonalQueryCacheSupport {

    private final ZonalReportingRepository reportingRepository;

    @Cacheable(cacheNames = CacheConfig.CACHE_ZONAL_SCHOOLS, key = "#officerUserId")
    @Transactional(readOnly = true)
    public List<ZonalSchoolAggregateResponse> fetchAssignedSchools(Long officerUserId) {
        return reportingRepository.fetchAssignedSchoolSummaries(officerUserId).stream()
                .map(p -> new ZonalSchoolAggregateResponse(
                        p.getSchoolId(),
                        p.getCensusNo(),
                        p.getSchoolName(),
                        p.getSchoolType(),
                        p.getProvince(),
                        p.getZone(),
                        p.getDistrict(),
                        Boolean.TRUE.equals(p.getActive()),
                        p.getTeacherCount() != null ? p.getTeacherCount() : 0L,
                        p.getClassCount() != null ? p.getClassCount() : 0L,
                        p.getTimetableStatus() != null ? p.getTimetableStatus() : "NONE",
                        p.getAvgTeacherLoad() != null ? p.getAvgTeacherLoad() : 0.0,
                        p.getMaxTeacherLoad() != null ? p.getMaxTeacherLoad() : 0,
                        p.getTeachersNoLessonsCount() != null ? p.getTeachersNoLessonsCount() : 0L,
                        p.getSubjectCoverageGapCount() != null ? p.getSubjectCoverageGapCount() : 0L,
                        p.getSubstitutionCount() != null ? p.getSubstitutionCount() : 0L,
                        toOffsetDateTime(p.getLastActivityAt())
                ))
                .toList();
    }

    @Cacheable(cacheNames = CacheConfig.CACHE_ZONAL_SCHOOL_DETAIL, key = "#officerUserId + ':' + #schoolId")
    @Transactional(readOnly = true)
    public List<ZonalSchoolDetailResponse.SubjectGapItem> fetchSubjectGaps(Long officerUserId, Long schoolId) {
        return reportingRepository.fetchSubjectCoverageGaps(officerUserId, schoolId).stream()
                .map(g -> new ZonalSchoolDetailResponse.SubjectGapItem(g.getSubjectCode(), g.getSubjectNameEn()))
                .toList();
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant != null ? instant.atOffset(ZoneOffset.UTC) : null;
    }
}
