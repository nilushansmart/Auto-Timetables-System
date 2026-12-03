package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.TimetableShare;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TimetableShareRepository extends JpaRepository<TimetableShare, Long> {

    List<TimetableShare> findBySchoolIdAndVersionIdAndActiveTrueOrderByCreatedAtDesc(Long schoolId, Long versionId);

    List<TimetableShare> findBySchoolIdAndActiveTrue(Long schoolId);

    Optional<TimetableShare> findFirstBySchoolIdAndVersionIdAndActiveTrueOrderByCreatedAtDesc(Long schoolId, Long versionId);

    interface ResolvedShareProjection {
        Long getShareId();
        Long getSchoolId();
        Long getVersionId();
    }

    @Query(value = "SELECT share_id AS shareId, school_id AS schoolId, version_id AS versionId FROM resolve_active_timetable_share(:token)", nativeQuery = true)
    Optional<ResolvedShareProjection> resolveActiveShare(@Param("token") String token);
}
