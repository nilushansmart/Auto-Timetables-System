package me.nilushan.timetables_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.zonal.ZonalComparisonResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalDashboardResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolAggregateResponse;
import me.nilushan.timetables_be.dto.zonal.ZonalSchoolDetailResponse;
import me.nilushan.timetables_be.service.ZonalReportingService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Read-only aggregate reporting controller for ZONAL_OFFICER users (FR-10.4).
 * Strictly exposes school-level aggregates and uncovered curriculum subject codes;
 * never returns individual teacher personal data (no names, staff numbers, emails, or schedules),
 * and provides zero write endpoints.
 */
@RestController
@Profile("!worker")
@RequestMapping("/api/v1/zonal")
@PreAuthorize("hasRole('ZONAL_OFFICER')")
@RequiredArgsConstructor
@Tag(name = "Zonal & Provincial Reporting", description = "Read-only aggregate reporting scoped to an officer's assigned schools, zones, or provinces (zero teacher PII)")
public class ZonalReportingController {

    private final ZonalReportingService reportingService;

    @GetMapping("/dashboard")
    @Operation(summary = "Cached aggregate overview dashboard across the officer's assigned schools")
    public ResponseEntity<ZonalDashboardResponse> dashboard() {
        return ResponseEntity.ok(reportingService.getDashboard());
    }

    @GetMapping("/schools")
    @Operation(summary = "List aggregate summaries for assigned schools with optional zone/district/province/schoolType/timetableStatus filters")
    public ResponseEntity<List<ZonalSchoolAggregateResponse>> schools(
            @RequestParam(required = false) String zone,
            @RequestParam(required = false) String district,
            @RequestParam(required = false) String province,
            @RequestParam(required = false) String schoolType,
            @RequestParam(required = false) String timetableStatus) {
        return ResponseEntity.ok(reportingService.getSchools(zone, district, province, schoolType, timetableStatus));
    }

    @GetMapping("/schools/{schoolId}")
    @Operation(summary = "Get aggregate summary and subject coverage gaps (curriculum codes only) for an assigned school")
    public ResponseEntity<ZonalSchoolDetailResponse> schoolDetail(@PathVariable Long schoolId) {
        return ResponseEntity.ok(reportingService.getSchoolDetail(schoolId));
    }

    @GetMapping("/compare")
    @Operation(summary = "Compare assigned schools grouped by zone, district, province, or schoolType")
    public ResponseEntity<ZonalComparisonResponse> compare(
            @RequestParam(defaultValue = "zone") String groupBy,
            @RequestParam(required = false) String zone,
            @RequestParam(required = false) String district,
            @RequestParam(required = false) String province,
            @RequestParam(required = false) String schoolType) {
        return ResponseEntity.ok(reportingService.compareSchools(groupBy, zone, district, province, schoolType));
    }

    @GetMapping("/export.csv")
    @Operation(summary = "Export filtered assigned-school aggregates as CSV")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) String zone,
            @RequestParam(required = false) String district,
            @RequestParam(required = false) String province,
            @RequestParam(required = false) String schoolType) {
        byte[] csv = reportingService.exportSchoolsCsv(zone, district, province, schoolType);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"zonal-school-aggregates.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csv);
    }
}
