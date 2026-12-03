package me.nilushan.timetables_be.solver.dto;

public record SolveJobRequest(
        Long termId,
        Integer timeLimitSeconds
) {}
