package me.nilushan.timetables_be.solver.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;
import me.nilushan.timetables_be.solver.dto.SolveJobRequest;
import me.nilushan.timetables_be.solver.dto.SolveJobResponse;
import me.nilushan.timetables_be.solver.service.SolveJobService;
import me.nilushan.timetables_be.solver.service.TimetableSolverService;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@Profile("!worker")
@RequiredArgsConstructor
@Tag(name = "Solver", description = "Asynchronous timetable generation jobs, live SSE progress, and cancellation")
public class SolverController {

    private final SolveJobService solveJobService;
    private final TimetableSolverService timetableSolverService;

    @PostMapping({"/api/solver/jobs", "/api/v1/solver/jobs"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Enqueue an asynchronous timetable solve job for a term")
    public ResponseEntity<SolveJobResponse> submitJob(
            @RequestParam(required = false) Long termId,
            @RequestParam(required = false) Integer timeLimitSeconds,
            @RequestBody(required = false) SolveJobRequest body) {
        Long resolvedTermId = termId != null ? termId : (body != null ? body.termId() : null);
        Integer resolvedLimit = timeLimitSeconds != null ? timeLimitSeconds : (body != null ? body.timeLimitSeconds() : null);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(solveJobService.submitJob(resolvedTermId, resolvedLimit));
    }

    @GetMapping({"/api/solver/jobs/{id}", "/api/v1/solver/jobs/{id}"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Get status, best scores, elapsed time, and errors for a solve job")
    public ResponseEntity<SolveJobResponse> getJob(@PathVariable Long id) {
        return ResponseEntity.ok(solveJobService.getJob(id));
    }

    @GetMapping({"/api/solver/jobs", "/api/v1/solver/jobs"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "List recent solve jobs for the authenticated school")
    public ResponseEntity<Page<SolveJobResponse>> listJobs(
            @RequestParam(required = false) Long termId,
            Pageable pageable) {
        return ResponseEntity.ok(solveJobService.listJobs(termId, pageable));
    }

    @DeleteMapping({"/api/solver/jobs/{id}", "/api/v1/solver/jobs/{id}"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Cancel a queued or running solve job")
    public ResponseEntity<SolveJobResponse> cancelJob(@PathVariable Long id) {
        return ResponseEntity.ok(solveJobService.cancelJob(id));
    }

    @PostMapping({"/api/solver/jobs/{id}/cancel", "/api/v1/solver/jobs/{id}/cancel"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Cancel a queued or running solve job (POST alias)")
    public ResponseEntity<SolveJobResponse> cancelJobPost(@PathVariable Long id) {
        return ResponseEntity.ok(solveJobService.cancelJob(id));
    }

    @GetMapping(
            value = {"/api/solver/jobs/{id}/events", "/api/v1/solver/jobs/{id}/events"},
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR', 'TEACHER')")
    @Operation(summary = "Stream live best-score and status updates for a solve job via Server-Sent Events (SSE)")
    public SseEmitter streamEvents(@PathVariable Long id) {
        return solveJobService.subscribeToJobEvents(id);
    }

    @GetMapping({"/api/solver/check", "/api/v1/solver/check"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Run pre-solve data feasibility checks for a term without queuing a job")
    public ResponseEntity<PreSolveCheckResult> preSolveCheck(@RequestParam Long termId) {
        return ResponseEntity.ok(timetableSolverService.checkDataForTerm(termId));
    }
}
