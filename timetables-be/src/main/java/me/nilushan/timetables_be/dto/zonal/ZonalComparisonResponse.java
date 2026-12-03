package me.nilushan.timetables_be.dto.zonal;

import java.util.List;

public record ZonalComparisonResponse(
        String groupBy,
        String filterZone,
        String filterDistrict,
        String filterProvince,
        String filterSchoolType,
        List<ZonalDashboardResponse.ZonalGroupSummary> groups,
        List<ZonalSchoolAggregateResponse> schools
) {}
