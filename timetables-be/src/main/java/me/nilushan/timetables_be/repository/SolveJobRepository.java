package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.SolveJob;
import me.nilushan.timetables_be.model.enums.JobStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SolveJobRepository extends JpaRepository<SolveJob, Long> {
    Optional<SolveJob> findBySchoolIdAndId(Long schoolId, Long id);
    Page<SolveJob> findBySchoolIdOrderByQueuedAtDesc(Long schoolId, Pageable pageable);
    Page<SolveJob> findBySchoolIdAndTermIdOrderByQueuedAtDesc(Long schoolId, Long termId, Pageable pageable);
    boolean existsBySchoolIdAndTermIdAndStatusIn(Long schoolId, Long termId, Collection<JobStatus> statuses);
    List<SolveJob> findBySchoolIdAndStatus(Long schoolId, JobStatus status);

    @Modifying
    @Query("UPDATE SolveJob j SET j.status = me.nilushan.timetables_be.model.enums.JobStatus.RUNNING, "
            + "j.startedAt = :startedAt WHERE j.id = :jobId AND j.schoolId = :schoolId "
            + "AND j.status = me.nilushan.timetables_be.model.enums.JobStatus.QUEUED")
    int claimQueuedJob(
            @Param("schoolId") Long schoolId,
            @Param("jobId") Long jobId,
            @Param("startedAt") OffsetDateTime startedAt);
}
