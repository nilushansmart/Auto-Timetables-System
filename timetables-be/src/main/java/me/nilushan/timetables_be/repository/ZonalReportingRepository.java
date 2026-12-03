package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.School;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface ZonalReportingRepository extends JpaRepository<School, Long> {

    interface ZonalSchoolSummaryProjection {
        Long getSchoolId();
        String getCensusNo();
        String getSchoolName();
        String getSchoolType();
        String getProvince();
        String getZone();
        String getDistrict();
        Boolean getActive();
        Long getTeacherCount();
        Long getClassCount();
        String getTimetableStatus();
        Double getAvgTeacherLoad();
        Integer getMaxTeacherLoad();
        Long getTeachersNoLessonsCount();
        Long getSubjectCoverageGapCount();
        Long getSubstitutionCount();
        Instant getLastActivityAt();
    }

    interface SubjectGapProjection {
        Long getSchoolId();
        String getSubjectCode();
        String getSubjectNameEn();
    }

    @Query(value = """
            SELECT school_id AS schoolId,
                   census_no AS censusNo,
                   school_name AS schoolName,
                   school_type AS schoolType,
                   province AS province,
                   zone AS zone,
                   district AS district,
                   active AS active,
                   teacher_count AS teacherCount,
                   class_count AS classCount,
                   timetable_status AS timetableStatus,
                   avg_teacher_load AS avgTeacherLoad,
                   max_teacher_load AS maxTeacherLoad,
                   teachers_no_lessons_count AS teachersNoLessonsCount,
                   subject_coverage_gap_count AS subjectCoverageGapCount,
                   substitution_count AS substitutionCount,
                   last_activity_at AS lastActivityAt
            FROM get_zonal_school_summaries(:userId)
            """, nativeQuery = true)
    List<ZonalSchoolSummaryProjection> fetchAssignedSchoolSummaries(@Param("userId") Long userId);

    @Query(value = """
            SELECT school_id AS schoolId,
                   subject_code AS subjectCode,
                   subject_name_en AS subjectNameEn
            FROM get_zonal_subject_coverage_gaps(:userId, :schoolId)
            """, nativeQuery = true)
    List<SubjectGapProjection> fetchSubjectCoverageGaps(
            @Param("userId") Long userId,
            @Param("schoolId") Long schoolId);
}
