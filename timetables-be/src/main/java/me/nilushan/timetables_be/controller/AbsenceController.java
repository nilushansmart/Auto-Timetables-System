package me.nilushan.timetables_be.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.dto.substitution.*;
import me.nilushan.timetables_be.service.SubstitutionService;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@Profile("!worker")
@RequestMapping("/api/v1/absences")
@PreAuthorize("hasAnyRole('COORDINATOR', 'SCHOOL_ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Teacher Absences", description = "Record/edit teacher absences, view affected published lessons, and fetch ranked substitute candidates")
public class AbsenceController {

    private final SubstitutionService substitutionService;

    @PostMapping
    @Operation(summary = "Record a teacher absence for a single date or date range (full day or specific periods)")
    public ResponseEntity<List<TeacherAbsenceResponse>> record(@Valid @RequestBody RecordAbsenceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(substitutionService.recordAbsences(request));
    }

    @GetMapping
    @Operation(summary = "List recorded absences within an optional date range and teacher filter")
    public ResponseEntity<List<TeacherAbsenceResponse>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long teacherId) {
        return ResponseEntity.ok(substitutionService.listAbsences(from, to, teacherId));
    }

    @GetMapping("/{absenceId}")
    @Operation(summary = "Get a teacher absence with its affected entries from the published timetable version")
    public ResponseEntity<TeacherAbsenceResponse> getById(@PathVariable Long absenceId) {
        return ResponseEntity.ok(substitutionService.getAbsence(absenceId));
    }

    @GetMapping("/{absenceId}/affected-entries")
    @Operation(summary = "List affected published timetable entries for an absence")
    public ResponseEntity<List<AffectedEntryResponse>> getAffectedEntries(@PathVariable Long absenceId) {
        return ResponseEntity.ok(substitutionService.getAffectedEntries(absenceId));
    }

    @PutMapping("/{absenceId}")
    @Operation(summary = "Edit an absence (full day / specific periods / reason)")
    public ResponseEntity<TeacherAbsenceResponse> update(
            @PathVariable Long absenceId,
            @Valid @RequestBody UpdateAbsenceRequest request) {
        return ResponseEntity.ok(substitutionService.updateAbsence(absenceId, request));
    }

    @DeleteMapping("/{absenceId}")
    @Operation(summary = "Delete an absence and clear its substitutions")
    public ResponseEntity<Void> delete(@PathVariable Long absenceId) {
        substitutionService.deleteAbsence(absenceId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{absenceId}/suggestions")
    @Operation(summary = "Get ranked substitute suggestions for every affected lesson of an absence")
    public ResponseEntity<List<EntrySuggestionsResponse>> getSuggestions(@PathVariable Long absenceId) {
        return ResponseEntity.ok(substitutionService.getSuggestionsForAbsence(absenceId));
    }

    @GetMapping("/{absenceId}/entries/{entryId}/suggestions")
    @Operation(summary = "Get ranked substitute suggestions for a specific affected lesson")
    public ResponseEntity<EntrySuggestionsResponse> getEntrySuggestions(
            @PathVariable Long absenceId,
            @PathVariable Long entryId) {
        return ResponseEntity.ok(substitutionService.getSuggestionsForEntry(absenceId, entryId));
    }

    @PutMapping("/{absenceId}/entries/{entryId}/substitution")
    @Operation(summary = "Assign or change a substitute teacher (or mark FREE_PERIOD / MERGE_CLASSES); returns 409 if substitute is busy")
    public ResponseEntity<SubstitutionSummaryResponse> assignSubstitution(
            @PathVariable Long absenceId,
            @PathVariable Long entryId,
            @Valid @RequestBody AssignSubstitutionRequest request) {
        return ResponseEntity.ok(substitutionService.assignSubstitution(absenceId, entryId, request));
    }

    @DeleteMapping("/{absenceId}/entries/{entryId}/substitution")
    @Operation(summary = "Remove an assigned substitution from an affected lesson")
    public ResponseEntity<Void> removeSubstitution(
            @PathVariable Long absenceId,
            @PathVariable Long entryId) {
        substitutionService.removeSubstitution(absenceId, entryId);
        return ResponseEntity.noContent().build();
    }
}
