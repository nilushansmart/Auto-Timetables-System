package me.nilushan.timetables_be.solver.service;

import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ConflictException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.model.entity.SolveJob;
import me.nilushan.timetables_be.model.entity.Term;
import me.nilushan.timetables_be.model.entity.TimetableVersion;
import me.nilushan.timetables_be.model.enums.JobStatus;
import me.nilushan.timetables_be.repository.SolveJobRepository;
import me.nilushan.timetables_be.repository.TermRepository;
import me.nilushan.timetables_be.repository.TimetableVersionRepository;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.AuditLogService;
import me.nilushan.timetables_be.service.SubscriptionService;
import me.nilushan.timetables_be.solver.config.SolverProperties;
import me.nilushan.timetables_be.solver.dto.*;
import me.nilushan.timetables_be.solver.queue.SolverQueueGateway;
import me.nilushan.timetables_be.solver.queue.SolverSseBroker;
import me.nilushan.timetables_be.solver.service.impl.SolveJobServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SolveJobServiceTest {

    @Mock
    private SolveJobRepository solveJobRepository;
    @Mock
    private TermRepository termRepository;
    @Mock
    private TimetableVersionRepository timetableVersionRepository;
    @Mock
    private TimetableSolverService timetableSolverService;
    @Mock
    private SolverQueueGateway queueGateway;
    @Mock
    private SolverSseBroker sseBroker;
    @Mock
    private SubscriptionService subscriptionService;
    @Mock
    private AuditLogService auditLogService;

    private SolverProperties properties;
    private SolveJobServiceImpl solveJobService;

    private final Long schoolId = 1L;
    private final Long termId = 10L;

    @BeforeEach
    void setUp() {
        TenantContext.setSchoolId(schoolId);
        properties = new SolverProperties();
        properties.setTimeLimitSeconds(30);
        properties.setMaxTimeLimitSeconds(300);

        PlatformTransactionManager txManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        };

        solveJobService = new SolveJobServiceImpl(
                solveJobRepository, termRepository, timetableVersionRepository,
                timetableSolverService, queueGateway, sseBroker, properties, txManager,
                subscriptionService, auditLogService
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void submitJob_enqueuesJobAndReturnsQueued() {
        when(termRepository.findBySchoolIdAndId(schoolId, termId))
                .thenReturn(Optional.of(Term.builder().id(termId).schoolId(schoolId).build()));
        when(solveJobRepository.existsBySchoolIdAndTermIdAndStatusIn(eq(schoolId), eq(termId), any()))
                .thenReturn(false);
        when(timetableSolverService.checkDataForTerm(termId))
                .thenReturn(PreSolveCheckResult.ok(List.of()));
        when(solveJobRepository.save(any(SolveJob.class))).thenAnswer(inv -> {
            SolveJob j = inv.getArgument(0);
            j.setId(99L);
            return j;
        });

        SolveJobResponse response = solveJobService.submitJob(termId, 20);

        assertThat(response.id()).isEqualTo(99L);
        assertThat(response.status()).isEqualTo(JobStatus.QUEUED);
        assertThat(response.timeLimitSec()).isEqualTo(20);

        ArgumentCaptor<SolveJobMessage> msgCaptor = ArgumentCaptor.forClass(SolveJobMessage.class);
        verify(queueGateway).enqueue(msgCaptor.capture());
        assertThat(msgCaptor.getValue().jobId()).isEqualTo(99L);
        assertThat(msgCaptor.getValue().schoolId()).isEqualTo(schoolId);
    }

    @Test
    void submitJob_whenActiveJobAlreadyExists_throwsConflict409() {
        when(termRepository.findBySchoolIdAndId(schoolId, termId))
                .thenReturn(Optional.of(Term.builder().id(termId).schoolId(schoolId).build()));
        when(solveJobRepository.existsBySchoolIdAndTermIdAndStatusIn(eq(schoolId), eq(termId), any()))
                .thenReturn(true);

        assertThatThrownBy(() -> solveJobService.submitJob(termId, 20))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already queued or running");

        verify(queueGateway, never()).enqueue(any());
    }

    @Test
    void submitJob_whenTimeLimitExceedsMax_throwsBadRequest() {
        assertThatThrownBy(() -> solveJobService.submitJob(termId, 999))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("between 1 and 300");

        verify(queueGateway, never()).enqueue(any());
    }

    @Test
    void submitJob_whenPreSolveInvalid_throwsPreSolveValidationExceptionWithoutQueuing() {
        when(termRepository.findBySchoolIdAndId(schoolId, termId))
                .thenReturn(Optional.of(Term.builder().id(termId).schoolId(schoolId).build()));
        when(solveJobRepository.existsBySchoolIdAndTermIdAndStatusIn(eq(schoolId), eq(termId), any()))
                .thenReturn(false);
        when(timetableSolverService.checkDataForTerm(termId))
                .thenReturn(PreSolveCheckResult.invalid(
                        List.of(new PreSolveIssue("TEACHER_SLOT_SHORTAGE", "Teacher overload")), List.of()));

        assertThatThrownBy(() -> solveJobService.submitJob(termId, 20))
                .isInstanceOf(PreSolveValidationException.class)
                .hasMessageContaining("Teacher overload");

        verify(solveJobRepository, never()).save(any());
        verify(queueGateway, never()).enqueue(any());
    }

    @Test
    void cancelJob_marksCancelledAndSignalsRedis() {
        SolveJob running = SolveJob.builder()
                .id(55L).schoolId(schoolId).termId(termId)
                .status(JobStatus.RUNNING)
                .startedAt(OffsetDateTime.now().minusSeconds(2))
                .build();
        when(solveJobRepository.findBySchoolIdAndId(schoolId, 55L)).thenReturn(Optional.of(running));
        when(solveJobRepository.save(any(SolveJob.class))).thenAnswer(inv -> inv.getArgument(0));

        SolveJobResponse res = solveJobService.cancelJob(55L);

        assertThat(res.status()).isEqualTo(JobStatus.CANCELLED);
        assertThat(res.finishedAt()).isNotNull();
        verify(queueGateway).markCancelled(55L);
        verify(queueGateway).publishEvent(argThat(e -> e.status() == JobStatus.CANCELLED && e.jobId().equals(55L)));
    }

    @Test
    void cancelJob_whenAlreadyDone_throwsConflict() {
        SolveJob done = SolveJob.builder()
                .id(56L).schoolId(schoolId).termId(termId).status(JobStatus.DONE).build();
        when(solveJobRepository.findBySchoolIdAndId(schoolId, 56L)).thenReturn(Optional.of(done));

        assertThatThrownBy(() -> solveJobService.cancelJob(56L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already DONE");

        verify(queueGateway, never()).markCancelled(any());
    }

    @Test
    void getJob_whenOwnedByAnotherSchool_throwsNotFound() {
        when(solveJobRepository.findBySchoolIdAndId(schoolId, 77L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> solveJobService.getJob(77L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getJob_whenDone_includesVersionId() {
        SolveJob done = SolveJob.builder()
                .id(88L).schoolId(schoolId).termId(termId)
                .status(JobStatus.DONE).bestHardScore(0).bestSoftScore(-12)
                .startedAt(OffsetDateTime.now().minusSeconds(5))
                .finishedAt(OffsetDateTime.now())
                .build();
        when(solveJobRepository.findBySchoolIdAndId(schoolId, 88L)).thenReturn(Optional.of(done));
        when(timetableVersionRepository.findBySchoolIdAndSolveJobId(schoolId, 88L))
                .thenReturn(Optional.of(TimetableVersion.builder().id(501L).build()));

        SolveJobResponse res = solveJobService.getJob(88L);

        assertThat(res.versionId()).isEqualTo(501L);
        assertThat(res.bestHardScore()).isZero();
        assertThat(res.bestSoftScore()).isEqualTo(-12);
        assertThat(res.elapsedMs()).isGreaterThanOrEqualTo(4000L);
    }
}
