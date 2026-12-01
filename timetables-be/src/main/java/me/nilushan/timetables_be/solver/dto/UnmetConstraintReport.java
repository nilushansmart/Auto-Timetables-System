package me.nilushan.timetables_be.solver.dto;

import java.util.List;

public record UnmetConstraintReport(
        int hardScore,
        int softScore,
        List<BrokenConstraint> brokenConstraints
) {
    public record BrokenConstraint(
            String constraintCode,
            int hardScoreImpact,
            int matchCount,
            String description,
            List<InvolvedLesson> lessons
    ) {}

    public record InvolvedLesson(
            Long lessonId,
            String subjectCode,
            String subjectName,
            String teacherName,
            List<String> classNames,
            List<String> assignedSlots
    ) {}
}
