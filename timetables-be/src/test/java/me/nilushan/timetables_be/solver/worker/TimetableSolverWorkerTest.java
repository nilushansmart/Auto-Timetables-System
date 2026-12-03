package me.nilushan.timetables_be.solver.worker;

import ai.timefold.solver.core.api.score.buildin.hardsoft.HardSoftScore;
import com.fasterxml.jackson.databind.ObjectMapper;
import me.nilushan.timetables_be.model.entity.*;
import me.nilushan.timetables_be.model.enums.JobStatus;
import me.nilushan.timetables_be.model.enums.RoomType;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.SchoolRepository;
import me.nilushan.timetables_be.repository.SolveJobRepository;
import me.nilushan.timetables_be.solver.config.SolverProperties;
import me.nilushan.timetables_be.solver.domain.*;
import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;
import me.nilushan.timetables_be.solver.dto.SolveJobEvent;
import me.nilushan.timetables_be.solver.dto.SolveJobMessage;
import me.nilushan.timetables_be.solver.queue.SolverQueueGateway;
import me.nilushan.timetables_be.solver.service.TimetableSolverService;
import me.nilushan.timetables_be.solver.service.impl.UnmetConstraintReportBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TimetableSolverWorkerTest {

    @Mock
    private SolverQueueGateway queueGateway;
    @Mock
    private SolveJobRepository solveJobRepository;
    @Mock
    private SchoolRepository schoolRepository;
    @Mock
    private TimetableSolverService timetableSolverService;
    @Mock
    private RedisMessageListenerContainer listenerContainer;

    private SolverProperties properties;
    private TimetableSolverWorker worker;

    private final Long schoolId = 1L;
    private final Long termId = 10L;

    @BeforeEach
    void setUp() {
        properties = new SolverProperties();
        properties.setTimeLimitSeconds(2);
        properties.setUnimprovedTimeLimitSeconds(1);
        properties.setMaxTimeLimitSeconds(60);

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

        worker = new TimetableSolverWorker(
                queueGateway, solveJobRepository, schoolRepository,
                timetableSolverService, new UnmetConstraintReportBuilder(new ObjectMapper()),
                properties, txManager, listenerContainer
        );
        lenient().when(queueGateway.tryClaimJob(anyLong())).thenReturn(true);
        worker.initSolverManagerForTest();
    }

    @Test
    void processMessage_whenClaimDeniedByPeerWorker_skipsDuplicateExecution() {
        when(queueGateway.tryClaimJob(999L)).thenReturn(false);

        worker.processMessage(new SolveJobMessage(999L, schoolId));

        verifyNoInteractions(solveJobRepository);
        verifyNoInteractions(timetableSolverService);
    }

    @AfterEach
    void tearDown() {
        worker.stop();
    }

    @Test
    void processMessage_solvesPersistsVersionAndMarksDone() {
        SolveJob job = SolveJob.builder()
                .id(100L).schoolId(schoolId).termId(termId).requestedBy(1L)
                .status(JobStatus.QUEUED).timeLimitSec(2).build();
        when(solveJobRepository.findBySchoolIdAndId(schoolId, 100L)).thenReturn(Optional.of(job));
        when(solveJobRepository.save(any(SolveJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(queueGateway.isCancelled(100L)).thenReturn(false);

        TimetableSolverService.PreparedSolveProblem prepared = buildSmallValidProblem();
        when(timetableSolverService.loadAndPrepareProblem(schoolId, termId)).thenReturn(prepared);

        TimetableVersion savedVersion = TimetableVersion.builder()
                .id(777L).schoolId(schoolId).termId(termId).solveJobId(100L).status(VersionStatus.DRAFT).build();
        when(timetableSolverService.persistSolvedSolution(eq(schoolId), any(), eq(1L), eq(100L), any(), isNull(), any()))
                .thenReturn(new TimetableSolverService.PersistedSolveResult(savedVersion, 2));

        worker.processMessage(new SolveJobMessage(100L, schoolId));

        assertThat(job.getStatus()).isEqualTo(JobStatus.DONE);
        assertThat(job.getBestHardScore()).isZero();
        assertThat(job.getFinishedAt()).isNotNull();

        verify(timetableSolverService).persistSolvedSolution(eq(schoolId), any(), eq(1L), eq(100L), any(), isNull(), any());
        ArgumentCaptor<SolveJobEvent> eventCaptor = ArgumentCaptor.forClass(SolveJobEvent.class);
        verify(queueGateway, atLeast(2)).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getAllValues())
                .extracting(SolveJobEvent::status)
                .contains(JobStatus.RUNNING, JobStatus.DONE);
        verify(queueGateway).clearAlive(100L);
    }

    @Test
    void processMessage_whenCancelled_marksCancelledAndDoesNotPersistVersion() {
        SolveJob job = SolveJob.builder()
                .id(101L).schoolId(schoolId).termId(termId).requestedBy(1L)
                .status(JobStatus.QUEUED).timeLimitSec(5).build();
        when(solveJobRepository.findBySchoolIdAndId(schoolId, 101L)).thenReturn(Optional.of(job));
        when(solveJobRepository.save(any(SolveJob.class))).thenAnswer(inv -> inv.getArgument(0));

        when(queueGateway.isCancelled(101L)).thenReturn(false, true, true, true);
        when(timetableSolverService.loadAndPrepareProblem(schoolId, termId)).thenReturn(buildSmallValidProblem());

        worker.processMessage(new SolveJobMessage(101L, schoolId));

        assertThat(job.getStatus()).isEqualTo(JobStatus.CANCELLED);
        assertThat(job.getFinishedAt()).isNotNull();
        verify(timetableSolverService, never()).persistSolvedSolution(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void processMessage_whenSolverThrows_marksFailedAndLeavesExistingDataUntouched() {
        SolveJob job = SolveJob.builder()
                .id(102L).schoolId(schoolId).termId(termId).requestedBy(1L)
                .status(JobStatus.QUEUED).timeLimitSec(5).build();
        when(solveJobRepository.findBySchoolIdAndId(schoolId, 102L)).thenReturn(Optional.of(job));
        when(solveJobRepository.save(any(SolveJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(queueGateway.isCancelled(102L)).thenReturn(false);
        when(timetableSolverService.loadAndPrepareProblem(schoolId, termId))
                .thenThrow(new IllegalStateException("Simulated database read failure"));

        worker.processMessage(new SolveJobMessage(102L, schoolId));

        assertThat(job.getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(job.getErrorMessage()).contains("Simulated database read failure");
        assertThat(job.getFinishedAt()).isNotNull();
        verify(timetableSolverService, never()).persistSolvedSolution(any(), any(), any(), any(), any(), any(), any());
        verify(queueGateway).publishEvent(argThat(e -> e.status() == JobStatus.FAILED && e.jobId().equals(102L)));
    }

    @Test
    void recoverStaleRunningJobs_marksOrphanedRunningJobsAsFailed() {
        School school = School.builder().id(schoolId).name("Demo").build();
        SolveJob staleJob = SolveJob.builder()
                .id(201L).schoolId(schoolId).termId(termId).status(JobStatus.RUNNING)
                .startedAt(OffsetDateTime.now().minusMinutes(5)).build();
        SolveJob healthyJob = SolveJob.builder()
                .id(202L).schoolId(schoolId).termId(termId).status(JobStatus.RUNNING)
                .startedAt(OffsetDateTime.now().minusSeconds(5)).build();

        when(schoolRepository.findAll()).thenReturn(List.of(school));
        when(solveJobRepository.findBySchoolIdAndStatus(schoolId, JobStatus.RUNNING))
                .thenReturn(List.of(staleJob, healthyJob));
        when(queueGateway.isAlive(201L)).thenReturn(false);
        when(queueGateway.isAlive(202L)).thenReturn(true);
        when(solveJobRepository.save(any(SolveJob.class))).thenAnswer(inv -> inv.getArgument(0));

        int recovered = worker.recoverStaleRunningJobs();

        assertThat(recovered).isEqualTo(1);
        assertThat(staleJob.getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(staleJob.getErrorMessage()).contains("Recovered stale RUNNING job");
        assertThat(healthyJob.getStatus()).isEqualTo(JobStatus.RUNNING);
        verify(queueGateway).publishEvent(argThat(e -> e.jobId().equals(201L) && e.status() == JobStatus.FAILED));
    }

    private TimetableSolverService.PreparedSolveProblem buildSmallValidProblem() {
        Term term = Term.builder().id(termId).schoolId(schoolId).termNo((short) 1).build();
        SolverTeacher teacher = SolverTeacher.builder().id(1L).fullName("Teacher 1").maxPeriodsDay((short) 4).build();
        SolverSubject subject = SolverSubject.builder().id(1L).code("ENG").nameEn("English").build();
        SolverTimeSlot slot1 = SolverTimeSlot.builder().id(1L).dayOfWeek((short) 1).periodNo((short) 1).firstPeriodOfDay(true).teachingPeriodIndexOnDay(0).build();
        SolverTimeSlot slot2 = SolverTimeSlot.builder().id(2L).dayOfWeek((short) 2).periodNo((short) 1).firstPeriodOfDay(true).teachingPeriodIndexOnDay(0).build();
        SolverRoom room1 = SolverRoom.builder().id(1L).name("Room 101").type(RoomType.CLASSROOM).capacity((short) 40).build();
        SolverClassGroup cg = SolverClassGroup.builder().id(1L).name("7-A").studentCount((short) 35).build();

        LessonOccurrence occ1 = LessonOccurrence.builder()
                .id(1L).lessonId(10L).occurrenceIndex(0).teacher(teacher).subject(subject)
                .classGroupIds(Set.of(1L)).maxPerDay((short) 1).requiredCapacity(35)
                .eligibleTimeSlots(List.of(slot1, slot2)).eligibleRooms(List.of(room1)).build();
        LessonOccurrence occ2 = LessonOccurrence.builder()
                .id(2L).lessonId(10L).occurrenceIndex(1).teacher(teacher).subject(subject)
                .classGroupIds(Set.of(1L)).maxPerDay((short) 1).requiredCapacity(35)
                .eligibleTimeSlots(List.of(slot1, slot2)).eligibleRooms(List.of(room1)).build();

        TimetableSolution problem = TimetableSolution.builder()
                .teachers(List.of(teacher))
                .classGroups(List.of(cg))
                .subjects(List.of(subject))
                .timeSlots(List.of(slot1, slot2))
                .rooms(List.of(room1))
                .lessonOccurrences(List.of(occ1, occ2))
                .score(HardSoftScore.ZERO)
                .build();

        return new TimetableSolverService.PreparedSolveProblem(
                term, PreSolveCheckResult.ok(List.of()), problem, Map.of(1L, cg)
        );
    }
}
