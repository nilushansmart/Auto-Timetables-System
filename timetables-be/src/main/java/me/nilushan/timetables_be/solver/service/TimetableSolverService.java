package me.nilushan.timetables_be.solver.service;

import me.nilushan.timetables_be.model.entity.Term;
import me.nilushan.timetables_be.model.entity.TimetableVersion;
import me.nilushan.timetables_be.solver.domain.SolverClassGroup;
import me.nilushan.timetables_be.solver.domain.TimetableSolution;
import me.nilushan.timetables_be.solver.dto.PreSolveCheckResult;
import me.nilushan.timetables_be.solver.dto.PreSolveIssue;

import java.util.List;
import java.util.Map;

/**
 * Shared solver preparation and result persistence logic.
 * Execution of Timefold SolverManager is delegated to the dedicated worker profile.
 */
public interface TimetableSolverService {

    PreSolveCheckResult checkDataForTerm(Long termId);

    PreparedSolveProblem loadAndPrepareProblem(Long schoolId, Long termId);

    PersistedSolveResult persistSolvedSolution(
            Long schoolId,
            Term term,
            Long createdByUserId,
            Long solveJobId,
            TimetableSolution solved,
            String constraintReportJson,
            List<PreSolveIssue> warnings
    );

    record PreparedSolveProblem(
            Term term,
            PreSolveCheckResult preSolveCheck,
            TimetableSolution problem,
            Map<Long, SolverClassGroup> classGroupMap
    ) {}

    record PersistedSolveResult(
            TimetableVersion version,
            int entriesCreated
    ) {}
}
