package me.nilushan.timetables_be.dto.platform;

import me.nilushan.timetables_be.model.enums.SchoolType;

import java.time.OffsetDateTime;
import java.util.List;

public record SchoolTemplateResponse(
        Long id,
        String code,
        String name,
        SchoolType schoolType,
        String description,
        int periodsPerDay,
        String gradesSummary,
        List<String> streams,
        List<String> mediums,
        int subjectsCount,
        OffsetDateTime createdAt
) {}
