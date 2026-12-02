package me.nilushan.timetables_be.dto.timetable;

import java.time.OffsetDateTime;

public record ShareLinkResponse(
        Long id,
        Long versionId,
        String token,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime revokedAt
) {}
