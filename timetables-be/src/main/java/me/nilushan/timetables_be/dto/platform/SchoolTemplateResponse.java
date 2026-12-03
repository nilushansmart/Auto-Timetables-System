package me.nilushan.timetables_be.dto.platform;

import me.nilushan.timetables_be.model.enums.SchoolType;

import java.time.OffsetDateTime;

public record SchoolTemplateResponse(
        Long id,
        String code,
        String name,
        SchoolType schoolType,
        String description,
        OffsetDateTime createdAt
) {}
