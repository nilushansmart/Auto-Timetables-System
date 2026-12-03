package me.nilushan.timetables_be.dto.substitution;

import java.util.List;

public record SubstituteCandidateResponse(
        Long teacherId,
        String staffNo,
        String fullName,
        String shortCode,
        boolean qualified,
        boolean mediumMatched,
        int score,
        int weeklyLoad,
        int dailyLoad,
        int recentSubstitutions,
        boolean teachesSameClass,
        boolean teachesSameGrade,
        boolean teachesSameLevel,
        List<String> reasons
) {}
