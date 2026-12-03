package me.nilushan.timetables_be.dto.zonal;

import java.time.OffsetDateTime;
import java.util.List;

public record ZonalOfficerResponse(
        Long userId,
        String email,
        String fullName,
        Boolean active,
        List<Long> schoolIds,
        List<RegionScopeResponse> regions,
        String passwordSetupToken,
        OffsetDateTime tokenExpiresAt,
        OffsetDateTime createdAt
) {
    public record RegionScopeResponse(Long id, String province, String zone) {}
}
