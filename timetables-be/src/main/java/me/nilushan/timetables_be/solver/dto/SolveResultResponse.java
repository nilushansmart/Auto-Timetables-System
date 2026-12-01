package me.nilushan.timetables_be.solver.dto;

import me.nilushan.timetables_be.model.enums.VersionStatus;

import java.util.List;

public record SolveResultResponse(
        Long versionId,
        Long termId,
        String versionName,
        VersionStatus status,
        int hardScore,
        int softScore,
        boolean feasible,
        long solveTimeMs,
        int entriesCreated,
        String message,
        List<PreSolveIssue> warnings
) {}
