package me.nilushan.timetables_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.substitution.SubstitutionFairnessReportResponse;
import me.nilushan.timetables_be.dto.substitution.TeacherAbsenceFrequencyItem;
import me.nilushan.timetables_be.dto.substitution.TeacherMonthlySubstitutionReportItem;
import me.nilushan.timetables_be.service.SubstitutionReportService;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/substitutions/reports")
@PreAuthorize("hasAnyRole('COORDINATOR', 'SCHOOL_ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Substitution Reports", description = "Monthly substitution counts, fairness distribution, and absence frequency reports")
public class SubstitutionReportController {

    private final SubstitutionReportService reportService;

    @GetMapping("/monthly")
    @Operation(summary = "Monthly substitution counts per teacher")
    public ResponseEntity<List<TeacherMonthlySubstitutionReportItem>> monthly(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        return ResponseEntity.ok(reportService.getMonthlyReport(year, month));
    }

    @GetMapping("/fairness")
    @Operation(summary = "Fairness report ranking teachers by total substitutions covered vs school average")
    public ResponseEntity<SubstitutionFairnessReportResponse> fairness(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(reportService.getFairnessReport(from, to));
    }

    @GetMapping("/absences")
    @Operation(summary = "Teacher absence frequency and lesson coverage summary")
    public ResponseEntity<List<TeacherAbsenceFrequencyItem>> absences(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(reportService.getAbsenceFrequencyReport(from, to));
    }
}
