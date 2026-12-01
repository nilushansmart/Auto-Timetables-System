package me.nilushan.timetables_be.solver.service;

import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;
import me.nilushan.timetables_be.solver.dto.SolveResultResponse;

/**
 * Orchestrates loading school/term data, running pre-solve checks, invoking Timefold Solver,
 * and persisting the generated DRAFT timetable version.
 */
public interface TimetableSolverService {

    SolveResultResponse solveForTerm(Long termId, Integer timeLimitSeconds);

    PreSolveCheckResult checkDataForTerm(Long termId);
}
