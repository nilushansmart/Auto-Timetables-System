package me.nilushan.timetables_be.solver.dto;

import me.nilushan.timetables_be.model.enums.JobStatus;

import java.time.OffsetDateTime;

public record SolveJobEvent(
        Long jobId,
        Long schoolId,
        Long termId,
        JobStatus status,
        String eventType,
        Integer bestHardScore,
        Integer bestSoftScore,
        Long elapsedMs,
        Long versionId,
        String message,
        OffsetDateTime timestamp
) {
    public boolean isTerminal() {
        return status == JobStatus.DONE || status == JobStatus.FAILED || status == JobStatus.CANCELLED;
    }
}
