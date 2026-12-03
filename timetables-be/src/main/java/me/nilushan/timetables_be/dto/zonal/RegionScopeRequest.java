package me.nilushan.timetables_be.dto.zonal;

import jakarta.validation.constraints.Size;

public record RegionScopeRequest(
        @Size(max = 50)
        String province,
        @Size(max = 80)
        String zone
) {}
