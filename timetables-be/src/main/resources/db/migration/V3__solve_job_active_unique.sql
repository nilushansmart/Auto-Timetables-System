-- Enforce at most one active (QUEUED or RUNNING) solve job per school per term
CREATE UNIQUE INDEX IF NOT EXISTS one_active_solve_job_per_term
    ON solve_job (school_id, term_id)
    WHERE status IN ('QUEUED', 'RUNNING');
