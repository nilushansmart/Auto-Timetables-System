package me.nilushan.timetables_be.solver.dto;

public record SolveJobMessage(
        Long jobId,
        Long schoolId
) {}
