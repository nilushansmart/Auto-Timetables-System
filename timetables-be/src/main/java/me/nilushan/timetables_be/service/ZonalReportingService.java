package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.zonal.ZonalComparisonResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalDashboardResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolAggregateResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolDetailResponse;

import java.util.List;

public interface ZonalReportingService {
    ZonalDashboardResponse getDashboard();
    List<ZonalSchoolAggregateResponse> getSchools(
            String zone, String district, String province, String schoolType, String timetableStatus);
    ZonalSchoolDetailResponse getSchoolDetail(Long schoolId);
    ZonalComparisonResponse compareSchools(
            String groupBy, String zone, String district, String province, String schoolType);
    byte[] exportSchoolsCsv(
            String zone, String district, String province, String schoolType);
}
