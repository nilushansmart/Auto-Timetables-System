package me.nilushan.timetables_be.dto.zonal;

import java.util.List;

public record ZonalSchoolDetailResponse(
        ZonalSchoolAggregateResponse summary,
        List<SubjectGapItem> subjectCoverageGaps
) {
    public record SubjectGapItem(String subjectCode, String subjectNameEn) {}
}
