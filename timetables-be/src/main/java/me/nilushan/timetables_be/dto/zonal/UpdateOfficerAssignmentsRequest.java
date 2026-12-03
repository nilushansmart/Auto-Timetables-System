package me.nilushan.timetables_be.dto.zonal;

import jakarta.validation.Valid;

import java.util.List;

public record UpdateOfficerAssignmentsRequest(
        List<Long> schoolIds,
        @Valid
        List<RegionScopeRequest> regions
) {}
