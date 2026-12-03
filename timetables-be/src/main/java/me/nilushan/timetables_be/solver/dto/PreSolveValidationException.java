package me.nilushan.timetables_be.solver.dto;

import lombok.Getter;

import java.util.List;

@Getter
public class PreSolveValidationException extends RuntimeException {

    private final List<PreSolveIssue> issues;

    public PreSolveValidationException(List<PreSolveIssue> issues) {
        super(buildSummaryMessage(issues));
        this.issues = List.copyOf(issues);
    }

    private static String buildSummaryMessage(List<PreSolveIssue> issues) {
        if (issues == null || issues.isEmpty()) {
            return "Pre-solve validation failed";
        }
        if (issues.size() == 1) {
            return issues.get(0).message();
        }
        return "Pre-solve validation failed with " + issues.size() + " issue(s): " + issues.get(0).message();
    }
}
