package me.nilushan.timetables_be.solver.queue;

import me.nilushan.timetables_be.solver.dto.SolveJobEvent;
import me.nilushan.timetables_be.solver.dto.SolveJobMessage;

import java.time.Duration;
import java.util.Optional;

public interface SolverQueueGateway {

    void enqueue(SolveJobMessage message);

    Optional<SolveJobMessage> popBlocking(Duration timeout);

    void markCancelled(Long jobId);

    boolean isCancelled(Long jobId);

    void clearCancelFlag(Long jobId);

    void markAlive(Long jobId);

    boolean isAlive(Long jobId);

    void clearAlive(Long jobId);

    void publishEvent(SolveJobEvent event);

    default boolean tryClaimJob(Long jobId) {
        return true;
    }

    default void releaseJobClaim(Long jobId) {
    }
}
