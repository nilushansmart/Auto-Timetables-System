package me.nilushan.timetables_be.solver.worker;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import ai.timefold.solver.core.api.solver.SolverJob;
import ai.timefold.solver.core.api.solver.SolverManager;
import ai.timefold.solver.core.config.constructionheuristic.ConstructionHeuristicPhaseConfig;
import ai.timefold.solver.core.config.constructionheuristic.placer.QueuedEntityPlacerConfig;
import ai.timefold.solver.core.config.heuristic.selector.common.SelectionCacheType;
import ai.timefold.solver.core.config.heuristic.selector.entity.EntitySelectorConfig;
import ai.timefold.solver.core.config.heuristic.selector.move.composite.UnionMoveSelectorConfig;
import ai.timefold.solver.core.config.heuristic.selector.move.factory.MoveListFactoryConfig;
import ai.timefold.solver.core.config.heuristic.selector.move.generic.ChangeMoveSelectorConfig;
import ai.timefold.solver.core.config.heuristic.selector.move.generic.SwapMoveSelectorConfig;
import ai.timefold.solver.core.config.heuristic.selector.value.ValueSelectorConfig;
import ai.timefold.solver.core.config.localsearch.LocalSearchPhaseConfig;
import ai.timefold.solver.core.config.solver.EnvironmentMode;
import ai.timefold.solver.core.config.solver.SolverConfig;
import ai.timefold.solver.core.config.solver.SolverManagerConfig;
import ai.timefold.solver.core.config.solver.termination.TerminationConfig;
import jakarta.annotation.PreDestroy;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.nilushan.timetables_be.model.entity.School;
import me.nilushan.timetables_be.model.entity.SolveJob;
import me.nilushan.timetables_be.model.enums.JobStatus;
import me.nilushan.timetables_be.observability.ErrorTracker;
import me.nilushan.timetables_be.repository.SchoolRepository;
import me.nilushan.timetables_be.repository.SolveJobRepository;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.solver.config.SolverProperties;
import me.nilushan.timetables_be.solver.constraints.TimetableConstraintProvider;
import me.nilushan.timetables_be.solver.domain.LessonOccurrence;
import me.nilushan.timetables_be.solver.domain.TimetableSolution;
import me.nilushan.timetables_be.solver.dto.PreSolveIssue;
import me.nilushan.timetables_be.solver.dto.SolveJobEvent;
import me.nilushan.timetables_be.solver.dto.SolveJobMessage;
import me.nilushan.timetables_be.solver.queue.SolverQueueGateway;
import me.nilushan.timetables_be.solver.service.TimetableSolverService;
import me.nilushan.timetables_be.solver.service.impl.UnmetConstraintReportBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Slf4j
@Component
@Profile("worker")
@RequiredArgsConstructor
public class TimetableSolverWorker {

    private final SolverQueueGateway queueGateway;
    private final SolveJobRepository solveJobRepository;
    private final SchoolRepository schoolRepository;
    private final TimetableSolverService timetableSolverService;
    private final UnmetConstraintReportBuilder unmetConstraintReportBuilder;
    private final SolverProperties properties;
    private final PlatformTransactionManager transactionManager;
    private final RedisMessageListenerContainer listenerContainer;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private SolverManager<TimetableSolution, Long> solverManager;
    private Thread workerThread;
    private MessageListener cancelListener;
    private volatile Long currentJobId;
    private MeterRegistry meterRegistry;
    private ErrorTracker errorTracker;

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Autowired(required = false)
    public void setErrorTracker(ErrorTracker errorTracker) {
        this.errorTracker = errorTracker;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        initSolverManager();

        registerCancelListener();
        recoverStaleRunningJobs();

        running.set(true);
        workerThread = new Thread(this::pollLoop, "solver-worker-loop");
        workerThread.setDaemon(false);
        workerThread.start();
        log.info("TimetableSolverWorker started (listening on queue '{}')", properties.getQueueKey());
    }

    void initSolverManagerForTest() {
        initSolverManager();
    }

    private void initSolverManager() {
        if (this.solverManager == null) {
            SolverConfig baseConfig = new SolverConfig()
                    .withEnvironmentMode(EnvironmentMode.REPRODUCIBLE)
                    .withSolutionClass(TimetableSolution.class)
                    .withEntityClasses(LessonOccurrence.class)
                    .withConstraintProviderClass(TimetableConstraintProvider.class)
                    .withPhases(
                            buildConstructionPhase("timeSlot", "timeSlotPlacerEntity"),
                            buildConstructionPhase("room", "roomPlacerEntity"),
                            new LocalSearchPhaseConfig().withMoveSelectorConfig(
                                    new UnionMoveSelectorConfig(List.of(
                                            new ChangeMoveSelectorConfig(),
                                            new SwapMoveSelectorConfig(),
                                            new MoveListFactoryConfig()
                                                    .withMoveListFactoryClass(GroupAndBlockMoveFactory.class)
                                                    .withCacheType(SelectionCacheType.STEP)
                                    ))
                            )
                    );

            this.solverManager = SolverManager.create(
                    baseConfig,
                    new SolverManagerConfig().withParallelSolverCount("1")
            );
        }
    }

    private ConstructionHeuristicPhaseConfig buildConstructionPhase(String variableName, String placerEntityId) {
        return new ConstructionHeuristicPhaseConfig()
                .withEntityPlacerConfig(new QueuedEntityPlacerConfig()
                        .withEntitySelectorConfig(new EntitySelectorConfig(LessonOccurrence.class).withId(placerEntityId))
                        .withMoveSelectorConfigs(new ChangeMoveSelectorConfig()
                                .withEntitySelectorConfig(new EntitySelectorConfig().withMimicSelectorRef(placerEntityId))
                                .withValueSelectorConfig(new ValueSelectorConfig(variableName))));
    }

    @PreDestroy
    public void stop() {
        running.set(false);
        Long activeId = currentJobId;
        if (activeId != null && solverManager != null) {
            try {
                solverManager.terminateEarly(activeId);
            } catch (Exception ignored) {
            }
        }
        if (cancelListener != null) {
            try {
                listenerContainer.removeMessageListener(cancelListener);
            } catch (Exception ignored) {
            }
        }
        if (workerThread != null) {
            workerThread.interrupt();
        }
        if (solverManager != null) {
            solverManager.close();
        }
        log.info("TimetableSolverWorker stopped cleanly");
    }

    private void registerCancelListener() {
        cancelListener = (message, pattern) -> {
            String rawId = new String(message.getBody(), StandardCharsets.UTF_8).trim();
            try {
                Long jobId = Long.parseLong(rawId);
                log.info("Received Redis cancel signal for solve job {}", jobId);
                if (solverManager != null) {
                    solverManager.terminateEarly(jobId);
                }
            } catch (NumberFormatException ignored) {
            }
        };
        listenerContainer.addMessageListener(cancelListener, new ChannelTopic(properties.getCancelChannel()));
    }

    public int recoverStaleRunningJobs() {
        int recoveredCount = 0;
        List<School> schools = schoolRepository.findAll();
        for (School school : schools) {
            TenantContext.setSchoolId(school.getId());
            try {
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                List<SolveJob> recoveredJobs = tx.execute(status -> {
                    List<SolveJob> runningJobs = solveJobRepository.findBySchoolIdAndStatus(school.getId(), JobStatus.RUNNING);
                    List<SolveJob> stale = new ArrayList<>();
                    for (SolveJob job : runningJobs) {
                        if (!queueGateway.isAlive(job.getId())) {
                            job.setStatus(JobStatus.FAILED);
                            job.setErrorMessage("Recovered stale RUNNING job after solver worker interruption");
                            job.setFinishedAt(OffsetDateTime.now());
                            stale.add(solveJobRepository.save(job));
                        }
                    }
                    return stale;
                });

                if (recoveredJobs != null) {
                    for (SolveJob job : recoveredJobs) {
                        recoveredCount++;
                        log.warn("Recovered stale RUNNING job {} for schoolId={}", job.getId(), school.getId());
                        queueGateway.publishEvent(new SolveJobEvent(
                                job.getId(), job.getSchoolId(), job.getTermId(),
                                JobStatus.FAILED, "FAILED",
                                job.getBestHardScore(), job.getBestSoftScore(),
                                computeElapsedMs(job), null,
                                job.getErrorMessage(), OffsetDateTime.now()
                        ));
                    }
                }
            } finally {
                TenantContext.clear();
            }
        }
        if (recoveredCount > 0) {
            log.info("Startup recovery marked {} stale RUNNING job(s) as FAILED", recoveredCount);
        }
        return recoveredCount;
    }

    private void pollLoop() {
        while (running.get()) {
            try {
                Optional<SolveJobMessage> nextOpt = queueGateway.popBlocking(
                        Duration.ofSeconds(properties.getPollTimeoutSeconds())
                );
                if (nextOpt.isPresent()) {
                    processMessage(nextOpt.get());
                }
            } catch (Exception e) {
                if (!running.get()) {
                    break;
                }
                log.error("Error in worker poll loop: {}", e.getMessage(), e);
                try {
                    Thread.sleep(1000L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    public void processMessage(SolveJobMessage msg) {
        Long jobId = msg.jobId();
        Long schoolId = msg.schoolId();
        if (!queueGateway.tryClaimJob(jobId)) {
            log.info("Solve job {} is already claimed by a peer worker; skipping duplicate processing", jobId);
            return;
        }
        currentJobId = jobId;
        TenantContext.setSchoolId(schoolId);
        long startNanos = System.nanoTime();

        try {
            // 1. Transition QUEUED -> RUNNING (or skip if already cancelled)
            SolveJob runningJob = markRunningIfEligible(schoolId, jobId);
            if (runningJob == null) {
                return;
            }
            if (meterRegistry != null) {
                meterRegistry.counter("solver.jobs.started").increment();
            }

            queueGateway.markAlive(jobId);
            queueGateway.publishEvent(new SolveJobEvent(
                    jobId, schoolId, runningJob.getTermId(),
                    JobStatus.RUNNING, "STARTED",
                    null, null, 0L, null,
                    "Solver job started", OffsetDateTime.now()
            ));

            // 2. Load school data & validate
            TimetableSolverService.PreparedSolveProblem prepared =
                    timetableSolverService.loadAndPrepareProblem(schoolId, runningJob.getTermId());

            if (!prepared.preSolveCheck().valid()) {
                String msgText = prepared.preSolveCheck().errors().stream()
                        .map(PreSolveIssue::message)
                        .collect(Collectors.joining("; "));
                markFailed(schoolId, jobId, "Pre-solve validation failed: " + msgText);
                return;
            }

            // 3. Configure termination & invoke SolverManager
            int timeLimit = Math.min(
                    Math.max(1, runningJob.getTimeLimitSec()),
                    properties.getMaxTimeLimitSeconds()
            );
            TerminationConfig termination = new TerminationConfig()
                    .withSpentLimit(Duration.ofSeconds(timeLimit));
            int unimprovedLimit = properties.getUnimprovedTimeLimitSeconds();
            if (unimprovedLimit > 0 && unimprovedLimit < timeLimit) {
                termination.withUnimprovedSpentLimit(Duration.ofSeconds(unimprovedLimit));
            }

            AtomicLong lastDbUpdateMs = new AtomicLong(0L);
            OffsetDateTime startedAt = runningJob.getStartedAt();

            SolverJob<TimetableSolution, Long> solverJob = solverManager.solveBuilder()
                    .withProblemId(jobId)
                    .withProblem(prepared.problem())
                    .withConfigOverride(new ai.timefold.solver.core.api.solver.SolverConfigOverride<TimetableSolution>()
                            .withTerminationConfig(termination))
                    .withBestSolutionEventConsumer(event ->
                            onBestSolutionChanged(schoolId, jobId, runningJob.getTermId(), startedAt, event.solution(), lastDbUpdateMs)
                    )
                    .withExceptionHandler((id, throwable) ->
                            log.error("SolverManager exception for job {}: {}", id, throwable.getMessage(), throwable)
                    )
                    .run();

            if (queueGateway.isCancelled(jobId)) {
                solverJob.terminateEarly();
            }

            TimetableSolution finalSolution = solverJob.getFinalBestSolution();

            // 4. Final cancellation check before saving any TimetableVersion
            if (solverJob.isTerminatedEarly() || queueGateway.isCancelled(jobId) || isCancelledInDb(schoolId, jobId)) {
                markCancelledAndNotify(schoolId, jobId, runningJob.getTermId(), startedAt);
                return;
            }

            // 5. Build broken-constraint report if infeasible, then persist TimetableVersion (DRAFT) + entries
            HardSoftScore finalScore = finalSolution.getScore() != null ? finalSolution.getScore() : HardSoftScore.ZERO;
            String constraintReportJson = !finalScore.isFeasible()
                    ? unmetConstraintReportBuilder.buildReportJson(finalSolution, prepared.classGroupMap())
                    : null;

            List<PreSolveIssue> warnings = new ArrayList<>(prepared.preSolveCheck().warnings());
            TimetableSolverService.PersistedSolveResult persisted = timetableSolverService.persistSolvedSolution(
                    schoolId,
                    prepared.term(),
                    runningJob.getRequestedBy(),
                    jobId,
                    finalSolution,
                    constraintReportJson,
                    warnings
            );

            SolveJob doneJob = markDone(schoolId, jobId, finalScore.hardScore(), finalScore.softScore());
            long elapsedMs = doneJob != null ? computeElapsedMs(doneJob) : 0L;

            queueGateway.publishEvent(new SolveJobEvent(
                    jobId, schoolId, runningJob.getTermId(),
                    JobStatus.DONE, "DONE",
                    finalScore.hardScore(), finalScore.softScore(),
                    elapsedMs, persisted.version().getId(),
                    String.format("Solved with %d hard / %d soft score (%d entries)",
                            finalScore.hardScore(), finalScore.softScore(), persisted.entriesCreated()),
                    OffsetDateTime.now()
            ));
            log.info("Solve job {} completed: score={}, versionId={}, entries={}",
                    jobId, finalScore, persisted.version().getId(), persisted.entriesCreated());
            if (meterRegistry != null) {
                meterRegistry.counter("solver.jobs.completed", "feasible", String.valueOf(finalScore.isFeasible())).increment();
                meterRegistry.timer("solver.jobs.duration").record(Duration.ofNanos(System.nanoTime() - startNanos));
            }

        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            markCancelledOrFailedAfterInterrupt(schoolId, jobId);
        } catch (Exception ex) {
            log.error("Solve job {} failed: {}", jobId, ex.getMessage(), ex);
            if (meterRegistry != null) {
                meterRegistry.counter("solver.jobs.failed").increment();
            }
            if (errorTracker != null) {
                errorTracker.captureException("solver-worker", ex, java.util.Map.of("jobId", jobId, "schoolId", schoolId));
            }
            if (queueGateway.isCancelled(jobId) || isCancelledInDb(schoolId, jobId)) {
                markCancelledAndNotify(schoolId, jobId, null, null);
            } else {
                markFailed(schoolId, jobId, ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
            }
        } finally {
            currentJobId = null;
            queueGateway.clearAlive(jobId);
            queueGateway.releaseJobClaim(jobId);
            TenantContext.clear();
        }
    }

    private void onBestSolutionChanged(
            Long schoolId,
            Long jobId,
            Long termId,
            OffsetDateTime startedAt,
            TimetableSolution bestSolution,
            AtomicLong lastDbUpdateMs
    ) {
        if (queueGateway.isCancelled(jobId)) {
            solverManager.terminateEarly(jobId);
            return;
        }
        HardSoftScore score = bestSolution.getScore();
        if (score == null) {
            return;
        }

        queueGateway.markAlive(jobId);
        long nowMs = System.currentTimeMillis();
        long prev = lastDbUpdateMs.get();
        if (nowMs - prev >= 250 && lastDbUpdateMs.compareAndSet(prev, nowMs)) {
            TenantContext.setSchoolId(schoolId);
            try {
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status ->
                        solveJobRepository.findBySchoolIdAndId(schoolId, jobId).ifPresent(job -> {
                            if (job.getStatus() == JobStatus.RUNNING) {
                                job.setBestHardScore(score.hardScore());
                                job.setBestSoftScore(score.softScore());
                                solveJobRepository.save(job);
                            }
                        })
                );
            } finally {
                TenantContext.clear();
            }
        }

        long elapsedMs = startedAt != null ? Math.max(0L, Duration.between(startedAt, OffsetDateTime.now()).toMillis()) : 0L;
        queueGateway.publishEvent(new SolveJobEvent(
                jobId, schoolId, termId,
                JobStatus.RUNNING, "PROGRESS",
                score.hardScore(), score.softScore(),
                elapsedMs, null,
                String.format("Best score: %d hard / %d soft", score.hardScore(), score.softScore()),
                OffsetDateTime.now()
        ));
    }

    private SolveJob markRunningIfEligible(Long schoolId, Long jobId) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return tx.execute(status -> {
            Optional<SolveJob> opt = solveJobRepository.findBySchoolIdAndId(schoolId, jobId);
            if (opt.isEmpty()) {
                log.warn("Solve job {} not found for schoolId={}, skipping", jobId, schoolId);
                return null;
            }
            SolveJob job = opt.get();
            if (job.getStatus() == JobStatus.CANCELLED || queueGateway.isCancelled(jobId)) {
                if (job.getStatus() != JobStatus.CANCELLED) {
                    job.setStatus(JobStatus.CANCELLED);
                    job.setFinishedAt(OffsetDateTime.now());
                    solveJobRepository.save(job);
                }
                queueGateway.publishEvent(new SolveJobEvent(
                        job.getId(), schoolId, job.getTermId(),
                        JobStatus.CANCELLED, "CANCELLED",
                        job.getBestHardScore(), job.getBestSoftScore(),
                        computeElapsedMs(job), null,
                        "Solve job cancelled before start", OffsetDateTime.now()
                ));
                return null;
            }
            if (job.getStatus() != JobStatus.QUEUED) {
                log.warn("Solve job {} has status {}, expected QUEUED; skipping", jobId, job.getStatus());
                return null;
            }
            job.setStatus(JobStatus.RUNNING);
            job.setStartedAt(OffsetDateTime.now());
            return solveJobRepository.save(job);
        });
    }

    private boolean isCancelledInDb(Long schoolId, Long jobId) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setReadOnly(true);
        return Boolean.TRUE.equals(tx.execute(status ->
                solveJobRepository.findBySchoolIdAndId(schoolId, jobId)
                        .map(j -> j.getStatus() == JobStatus.CANCELLED)
                        .orElse(false)
        ));
    }

    private SolveJob markDone(Long schoolId, Long jobId, int hardScore, int softScore) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        return tx.execute(status -> solveJobRepository.findBySchoolIdAndId(schoolId, jobId)
                .map(job -> {
                    job.setStatus(JobStatus.DONE);
                    job.setBestHardScore(hardScore);
                    job.setBestSoftScore(softScore);
                    job.setFinishedAt(OffsetDateTime.now());
                    return solveJobRepository.save(job);
                })
                .orElse(null));
    }

    private void markCancelledAndNotify(Long schoolId, Long jobId, Long termId, OffsetDateTime startedAt) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        SolveJob updated = tx.execute(status -> solveJobRepository.findBySchoolIdAndId(schoolId, jobId)
                .map(job -> {
                    if (job.getStatus() != JobStatus.CANCELLED) {
                        job.setStatus(JobStatus.CANCELLED);
                    }
                    if (job.getFinishedAt() == null) {
                        job.setFinishedAt(OffsetDateTime.now());
                    }
                    return solveJobRepository.save(job);
                })
                .orElse(null));

        long elapsedMs = updated != null
                ? computeElapsedMs(updated)
                : (startedAt != null ? Duration.between(startedAt, OffsetDateTime.now()).toMillis() : 0L);

        queueGateway.publishEvent(new SolveJobEvent(
                jobId, schoolId, updated != null ? updated.getTermId() : termId,
                JobStatus.CANCELLED, "CANCELLED",
                updated != null ? updated.getBestHardScore() : null,
                updated != null ? updated.getBestSoftScore() : null,
                elapsedMs, null,
                "Solve job cancelled", OffsetDateTime.now()
        ));
    }

    private void markFailed(Long schoolId, Long jobId, String errorMessage) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        SolveJob updated = tx.execute(status -> solveJobRepository.findBySchoolIdAndId(schoolId, jobId)
                .map(job -> {
                    job.setStatus(JobStatus.FAILED);
                    job.setErrorMessage(errorMessage);
                    job.setFinishedAt(OffsetDateTime.now());
                    return solveJobRepository.save(job);
                })
                .orElse(null));

        if (updated != null) {
            queueGateway.publishEvent(new SolveJobEvent(
                    jobId, schoolId, updated.getTermId(),
                    JobStatus.FAILED, "FAILED",
                    updated.getBestHardScore(), updated.getBestSoftScore(),
                    computeElapsedMs(updated), null,
                    errorMessage, OffsetDateTime.now()
            ));
        }
    }

    private void markCancelledOrFailedAfterInterrupt(Long schoolId, Long jobId) {
        if (queueGateway.isCancelled(jobId) || isCancelledInDb(schoolId, jobId)) {
            markCancelledAndNotify(schoolId, jobId, null, null);
        } else {
            markFailed(schoolId, jobId, "Worker thread interrupted during solve");
        }
    }

    private long computeElapsedMs(SolveJob job) {
        if (job.getStartedAt() == null) {
            return 0L;
        }
        OffsetDateTime end = job.getFinishedAt() != null ? job.getFinishedAt() : OffsetDateTime.now();
        return Math.max(0L, Duration.between(job.getStartedAt(), end).toMillis());
    }
}
