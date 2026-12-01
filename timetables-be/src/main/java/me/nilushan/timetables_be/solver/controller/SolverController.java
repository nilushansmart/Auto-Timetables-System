package me.nilushan.timetables_be.solver.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;
import me.nilushan.timetables_be.solver.dto.SolveResultResponse;
import me.nilushan.timetables_be.solver.service.TimetableSolverService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@Tag(name = "Solver", description = "Automatic timetable generation using Timefold Solver")
public class SolverController {

    private final TimetableSolverService timetableSolverService;

    @PostMapping({"/api/solver/solve", "/api/v1/solver/solve"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Synchronously solve timetable for a term and save as a new DRAFT version (temporary test endpoint)")
    public ResponseEntity<SolveResultResponse> solve(
            @RequestParam Long termId,
            @RequestParam(required = false) Integer timeLimitSeconds) {
        return ResponseEntity.ok(timetableSolverService.solveForTerm(termId, timeLimitSeconds));
    }

    @GetMapping({"/api/solver/check", "/api/v1/solver/check"})
    @PreAuthorize("hasAnyRole('SCHOOL_ADMIN', 'COORDINATOR')")
    @Operation(summary = "Run pre-solve data feasibility checks for a term without starting the solver")
    public ResponseEntity<PreSolveCheckResult> preSolveCheck(@RequestParam Long termId) {
        return ResponseEntity.ok(timetableSolverService.checkDataForTerm(termId));
    }
}
