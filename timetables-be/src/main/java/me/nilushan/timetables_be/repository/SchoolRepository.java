package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.School;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface SchoolRepository extends JpaRepository<School, Long> {
    Optional<School> findByCensusNo(String censusNo);
    Page<School> findByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);
    Page<School> findAllByOrderByCreatedAtDesc(Pageable pageable);
    List<School> findByDeletedAtIsNotNullAndPurgeAfterBefore(OffsetDateTime cutoff);

    interface PlatformSchoolUsageProjection {
        Long getSchoolId();
        Long getTeacherCount();
        Long getClassCount();
        Instant getLastLoginAt();
        Instant getLastTimetableGeneratedAt();
    }

    @Query(value = "SELECT school_id AS schoolId, teacher_count AS teacherCount, class_count AS classCount, last_login_at AS lastLoginAt, last_timetable_generated_at AS lastTimetableGeneratedAt FROM get_platform_school_usage_stats()", nativeQuery = true)
    List<PlatformSchoolUsageProjection> fetchPlatformSchoolUsageStats();

    @Modifying
    @Query(value = "SELECT purge_school_data(:schoolId)", nativeQuery = true)
    void purgeSchoolData(@Param("schoolId") Long schoolId);
}
