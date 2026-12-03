package me.nilushan.timetables_be.solver.dto;

import java.util.List;

public record PreSolveCheckResult(
        boolean valid,
        List<PreSolveIssue> errors,
        List<PreSolveIssue> warnings
) {
    public static PreSolveCheckResult ok(List<PreSolveIssue> warnings) {
        return new PreSolveCheckResult(true, List.of(), warnings == null ? List.of() : List.copyOf(warnings));
    }

    public static PreSolveCheckResult invalid(List<PreSolveIssue> errors, List<PreSolveIssue> warnings) {
        return new PreSolveCheckResult(false, List.copyOf(errors), warnings == null ? List.of() : List.copyOf(warnings));
    }
}
