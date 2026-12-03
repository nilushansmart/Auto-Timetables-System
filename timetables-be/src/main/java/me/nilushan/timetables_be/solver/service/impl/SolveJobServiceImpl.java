package me.nilushan.timetables_be.solver.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.exception.UnauthorizedException;
import me.nilushan.timetables_be.model.entity.SolveJob;
import me.nilushan.timetables_be.model.entity.TimetableVersion;
import me.nilushan.timetables_be.model.enums.JobStatus;
import me.nilushan.timetables_be.repository.SolveJobRepository;
import me.nilushan.timetables_be.repository.TermRepository;
import me.nilushan.timetables_be.repository.TimetableVersionRepository;
import me.nilushan.timetables_be.security.CustomUserDetails;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.SubscriptionService;
import me.nilushan.timetables_be.solver.config.SolverProperties;
import me.nilushan.timetables_be.solver.dto.*;
import me.nilushan.timetables_be.solver.queue.SolverQueueGateway;
import me.nilushan.timetables_be.solver.queue.SolverSseBroker;
import me.nilushan.timetables_be.solver.service.SolveJobService;
import me.nilushan.timetables_be.solver.service.TimetableSolverService;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

@Slf4j
@Service
@Profile("!worker")
@RequiredArgsConstructor
public class SolveJobServiceImpl implements SolveJobService {

    private static final List<JobStatus> ACTIVE_STATUSES = List.of(JobStatus.QUEUED, JobStatus.RUNNING);

    private final SolveJobRepository solveJobRepository;
    private final TermRepository termRepository;
    private final TimetableVersionRepository timetableVersionRepository;
    private final TimetableSolverService timetableSolverService;
    private final SolverQueueGateway queueGateway;
    private final SolverSseBroker sseBroker;
    private final SolverProperties solverProperties;
    private final PlatformTransactionManager transactionManager;
    private final SubscriptionService subscriptionService;
    private final AuditLogService auditLogService;

    @Override
    public SolveJobResponse submitJob(Long termId, Integer timeLimitSeconds) {
        if (termId == null) {
            throw new BadRequestException("termId is required");
        }
        Long schoolId = getRequiredSchoolId();
        Long userId = getCurrentUserId();

        subscriptionService.assertGenerationAllowed(schoolId);

        int effectiveLimitSec = timeLimitSeconds != null
                ? timeLimitSeconds
                : solverProperties.getTimeLimitSeconds();
        if (effectiveLimitSec < 1 || effectiveLimitSec > solverProperties.getMaxTimeLimitSeconds()) {
            throw new BadRequestException("timeLimitSeconds must be between 1 and " + solverProperties.getMaxTimeLimitSeconds());
        }

        // Validate term & active job guard inside read tx
        TransactionTemplate readTx = new TransactionTemplate(transactionManager);
        readTx.setReadOnly(true);
        readTx.executeWithoutResult(status -> {
            termRepository.findBySchoolIdAndId(schoolId, termId)
                    .orElseThrow(() -> new ResourceNotFoundException("Term", termId));
            if (solveJobRepository.existsBySchoolIdAndTermIdAndStatusIn(schoolId, termId, ACTIVE_STATUSES)) {
                throw new ConflictException("An active solve job is already queued or running for term " + termId);
            }
        });

        // Pre-solve feasibility check before queuing
        PreSolveCheckResult checkResult = timetableSolverService.checkDataForTerm(termId);
        if (!checkResult.valid()) {
            throw new PreSolveValidationException(checkResult.errors());
        }

        // Persist QUEUED job in its own committed transaction BEFORE pushing to Redis
        SolveJob savedJob;
        try {
            TransactionTemplate writeTx = new TransactionTemplate(transactionManager);
            savedJob = writeTx.execute(status -> {
                SolveJob job = SolveJob.builder()
                        .schoolId(schoolId)
                        .termId(termId)
                        .requestedBy(userId)
                        .status(JobStatus.QUEUED)
                        .timeLimitSec(effectiveLimitSec)
                        .queuedAt(OffsetDateTime.now())
                        .build();
                return solveJobRepository.save(job);
            });
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("An active solve job is already queued or running for term " + termId);
        }

        if (savedJob == null) {
            throw new IllegalStateException("Failed to create solve job");
        }

        try {
            queueGateway.clearCancelFlag(savedJob.getId());
            queueGateway.enqueue(new SolveJobMessage(savedJob.getId(), schoolId));
            auditLogService.log(schoolId, userId, "SOLVE_JOB_SUBMITTED", "solve_job", savedJob.getId(),
                    java.util.Map.of("termId", termId, "timeLimitSec", effectiveLimitSec));
            log.info("Enqueued solve job {} for schoolId={}, termId={}", savedJob.getId(), schoolId, termId);
        } catch (Exception ex) {
            log.error("Failed to push solve job {} to Redis queue: {}", savedJob.getId(), ex.getMessage());
            TransactionTemplate failTx = new TransactionTemplate(transactionManager);
            failTx.executeWithoutResult(status -> {
                solveJobRepository.findBySchoolIdAndId(schoolId, savedJob.getId()).ifPresent(j -> {
                    j.setStatus(JobStatus.FAILED);
                    j.setErrorMessage("Failed to enqueue job to Redis: " + ex.getMessage());
                    j.setFinishedAt(OffsetDateTime.now());
                    solveJobRepository.save(j);
                });
            });
            throw new IllegalStateException("Failed to enqueue solve job: " + ex.getMessage(), ex);
        }

        return mapToResponse(savedJob, null);
    }

    @Override
    public SolveJobResponse getJob(Long jobId) {
        Long schoolId = getRequiredSchoolId();
        TransactionTemplate readTx = new TransactionTemplate(transactionManager);
        readTx.setReadOnly(true);
        return readTx.execute(status -> {
            SolveJob job = solveJobRepository.findBySchoolIdAndId(schoolId, jobId)
                    .orElseThrow(() -> new ResourceNotFoundException("SolveJob", jobId));
            Long versionId = resolveVersionId(schoolId, job);
            return mapToResponse(job, versionId);
        });
    }

    @Override
    public Page<SolveJobResponse> listJobs(Long termId, Pageable pageable) {
        Long schoolId = getRequiredSchoolId();
        TransactionTemplate readTx = new TransactionTemplate(transactionManager);
        readTx.setReadOnly(true);
        return readTx.execute(status -> {
            Page<SolveJob> page = termId != null
                    ? solveJobRepository.findBySchoolIdAndTermIdOrderByQueuedAtDesc(schoolId, termId, pageable)
                    : solveJobRepository.findBySchoolIdOrderByQueuedAtDesc(schoolId, pageable);
            return page.map(job -> mapToResponse(job, resolveVersionId(schoolId, job)));
        });
    }

    @Override
    public SolveJobResponse cancelJob(Long jobId) {
        Long schoolId = getRequiredSchoolId();
        TransactionTemplate writeTx = new TransactionTemplate(transactionManager);
        SolveJob cancelled = writeTx.execute(status -> {
            SolveJob job = solveJobRepository.findBySchoolIdAndId(schoolId, jobId)
                    .orElseThrow(() -> new ResourceNotFoundException("SolveJob", jobId));
            if (job.getStatus() == JobStatus.DONE
                    || job.getStatus() == JobStatus.FAILED
                    || job.getStatus() == JobStatus.CANCELLED) {
                throw new ConflictException("Solve job " + jobId + " is already " + job.getStatus() + " and cannot be cancelled");
            }
            job.setStatus(JobStatus.CANCELLED);
            job.setFinishedAt(OffsetDateTime.now());
            return solveJobRepository.save(job);
        });

        queueGateway.markCancelled(jobId);

        if (cancelled != null) {
            queueGateway.publishEvent(new SolveJobEvent(
                    cancelled.getId(),
                    cancelled.getSchoolId(),
                    cancelled.getTermId(),
                    JobStatus.CANCELLED,
                    "CANCELLED",
                    cancelled.getBestHardScore(),
                    cancelled.getBestSoftScore(),
                    computeElapsedMs(cancelled),
                    null,
                    "Solve job cancelled by user",
                    OffsetDateTime.now()
            ));
        }

        return mapToResponse(cancelled, null);
    }

    @Override
    public SseEmitter subscribeToJobEvents(Long jobId) {
        SolveJobResponse snapshot = getJob(jobId);
        SolveJobEvent initialEvent = new SolveJobEvent(
                snapshot.id(),
                snapshot.schoolId(),
                snapshot.termId(),
                snapshot.status(),
                snapshot.status().name(),
                snapshot.bestHardScore(),
                snapshot.bestSoftScore(),
                snapshot.elapsedMs(),
                snapshot.versionId(),
                snapshot.errorMessage(),
                OffsetDateTime.now()
        );
        return sseBroker.subscribe(jobId, initialEvent);
    }

    private Long resolveVersionId(Long schoolId, SolveJob job) {
        if (job.getStatus() != JobStatus.DONE) {
            return null;
        }
        return timetableVersionRepository.findBySchoolIdAndSolveJobId(schoolId, job.getId())
                .map(TimetableVersion::getId)
                .orElse(null);
    }

    private SolveJobResponse mapToResponse(SolveJob job, Long versionId) {
        return new SolveJobResponse(
                job.getId(),
                job.getSchoolId(),
                job.getTermId(),
                job.getRequestedBy(),
                job.getStatus(),
                job.getTimeLimitSec(),
                job.getBestHardScore(),
                job.getBestSoftScore(),
                computeElapsedMs(job),
                job.getErrorMessage(),
                versionId,
                job.getQueuedAt(),
                job.getStartedAt(),
                job.getFinishedAt()
        );
    }

    private long computeElapsedMs(SolveJob job) {
        if (job.getStartedAt() == null) {
            return 0L;
        }
        OffsetDateTime end = job.getFinishedAt() != null ? job.getFinishedAt() : OffsetDateTime.now();
        return Math.max(0L, Duration.between(job.getStartedAt(), end).toMillis());
    }

    private Long getRequiredSchoolId() {
        Long schoolId = TenantContext.getSchoolId();
        if (schoolId == null) {
            throw new UnauthorizedException("Tenant context required: no school ID found in authentication");
        }
        return schoolId;
    }

    private Long getCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getId();
        }
        return null;
    }
}
