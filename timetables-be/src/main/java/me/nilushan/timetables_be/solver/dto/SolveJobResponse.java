package me.nilushan.timetables_be.solver.dto;

import me.nilushan.timetables_be.model.enums.JobStatus;

import java.time.OffsetDateTime;

public record SolveJobResponse(
        Long id,
        Long schoolId,
        Long termId,
        Long requestedBy,
        JobStatus status,
        Integer timeLimitSec,
        Integer bestHardScore,
        Integer bestSoftScore,
        Long elapsedMs,
        String errorMessage,
        Long versionId,
        OffsetDateTime queuedAt,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt
) {}
