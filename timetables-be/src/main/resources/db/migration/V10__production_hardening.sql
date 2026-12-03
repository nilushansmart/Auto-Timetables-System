-- =====================================================================
-- V10: Production Hardening - Safe RLS NULLIF Policies & Refresh Tokens
-- =====================================================================

-- 1. Harden app_user RLS policy against empty string app.school_id
DROP POLICY IF EXISTS tenant_isolation ON app_user;
CREATE POLICY tenant_isolation ON app_user
    FOR ALL
    USING (
        current_setting('app.school_id', true) IS NULL
        OR current_setting('app.school_id', true) = ''
        OR school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
    )
    WITH CHECK (
        current_setting('app.school_id', true) IS NULL
        OR current_setting('app.school_id', true) = ''
        OR school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
    );

-- 2. Harden direct tenant table RLS policies (skip audit_log which V6 already hardened)
DO $$
DECLARE
    tbl text;
BEGIN
    FOR tbl IN
        SELECT unnest(ARRAY[
            'teacher', 'academic_year', 'term', 'calendar_event', 'time_slot',
            'grade', 'stream', 'class_group', 'subject', 'room',
            'subject_basket', 'lesson_group', 'lesson', 'constraint_config',
            'solve_job', 'timetable_version', 'timetable_entry',
            'teacher_absence', 'substitution'
        ])
    LOOP
        EXECUTE format('DROP POLICY IF EXISTS tenant_isolation ON %I', tbl);
        EXECUTE format(
            'CREATE POLICY tenant_isolation ON %I FOR ALL ' ||
            'USING (school_id = NULLIF(current_setting(''app.school_id'', true), '''')::BIGINT) ' ||
            'WITH CHECK (school_id = NULLIF(current_setting(''app.school_id'', true), '''')::BIGINT)',
            tbl
        );
    END LOOP;
END $$;

-- 3. Enforce RLS on password_setup_token
ALTER TABLE password_setup_token ENABLE ROW LEVEL SECURITY;
ALTER TABLE password_setup_token FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation ON password_setup_token;
CREATE POLICY tenant_isolation ON password_setup_token
    FOR ALL
    USING (
        current_setting('app.school_id', true) IS NULL
        OR current_setting('app.school_id', true) = ''
        OR current_setting('app.platform_admin', true) = 'true'
        OR EXISTS (SELECT 1 FROM app_user u WHERE u.id = user_id)
    )
    WITH CHECK (
        current_setting('app.school_id', true) IS NULL
        OR current_setting('app.school_id', true) = ''
        OR current_setting('app.platform_admin', true) = 'true'
        OR EXISTS (SELECT 1 FROM app_user u WHERE u.id = user_id)
    );

-- 4. Refresh tokens for short-lived JWT rotation & revocation
CREATE TABLE IF NOT EXISTS refresh_token (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    school_id   BIGINT REFERENCES school(id) ON DELETE CASCADE,
    token_hash  VARCHAR(128) NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_refresh_token_user ON refresh_token (user_id);
CREATE INDEX IF NOT EXISTS idx_refresh_token_expires ON refresh_token (expires_at);

ALTER TABLE refresh_token ENABLE ROW LEVEL SECURITY;
ALTER TABLE refresh_token FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation ON refresh_token;
CREATE POLICY tenant_isolation ON refresh_token
    FOR ALL
    USING (
        current_setting('app.school_id', true) IS NULL
        OR current_setting('app.school_id', true) = ''
        OR current_setting('app.platform_admin', true) = 'true'
        OR school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
    )
    WITH CHECK (
        current_setting('app.school_id', true) IS NULL
        OR current_setting('app.school_id', true) = ''
        OR current_setting('app.platform_admin', true) = 'true'
        OR school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
    );

-- 5. Keep PDPA purge_school_data aligned with refresh_token
CREATE OR REPLACE FUNCTION purge_school_data(p_school_id BIGINT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
AS $$
BEGIN
    PERFORM set_config('app.school_id', p_school_id::TEXT, true);
    PERFORM set_config('app.platform_admin', 'true', true);

    DELETE FROM officer_school_assignment WHERE school_id = p_school_id;
    DELETE FROM notification WHERE school_id = p_school_id;
    DELETE FROM timetable_share WHERE school_id = p_school_id;
    DELETE FROM substitution WHERE school_id = p_school_id;
    DELETE FROM teacher_absence WHERE school_id = p_school_id;
    DELETE FROM timetable_entry WHERE school_id = p_school_id;
    DELETE FROM timetable_version WHERE school_id = p_school_id;
    DELETE FROM solve_job WHERE school_id = p_school_id;
    DELETE FROM lesson_class WHERE lesson_id IN (SELECT id FROM lesson WHERE school_id = p_school_id);
    DELETE FROM lesson WHERE school_id = p_school_id;
    DELETE FROM lesson_group WHERE school_id = p_school_id;
    DELETE FROM basket_subject WHERE basket_id IN (SELECT id FROM subject_basket WHERE school_id = p_school_id);
    DELETE FROM subject_basket WHERE school_id = p_school_id;
    DELETE FROM teacher_subject WHERE teacher_id IN (SELECT id FROM teacher WHERE school_id = p_school_id);
    DELETE FROM teacher_availability WHERE teacher_id IN (SELECT id FROM teacher WHERE school_id = p_school_id);
    DELETE FROM class_group WHERE school_id = p_school_id;
    DELETE FROM stream WHERE school_id = p_school_id;
    DELETE FROM grade WHERE school_id = p_school_id;
    DELETE FROM subject WHERE school_id = p_school_id;
    DELETE FROM room WHERE school_id = p_school_id;
    DELETE FROM time_slot WHERE school_id = p_school_id;
    DELETE FROM calendar_event WHERE school_id = p_school_id;
    DELETE FROM term WHERE school_id = p_school_id;
    DELETE FROM academic_year WHERE school_id = p_school_id;
    DELETE FROM constraint_config WHERE school_id = p_school_id;
    DELETE FROM refresh_token WHERE user_id IN (SELECT id FROM app_user WHERE school_id = p_school_id);
    DELETE FROM password_setup_token WHERE user_id IN (SELECT id FROM app_user WHERE school_id = p_school_id);
    DELETE FROM audit_log WHERE school_id = p_school_id;
    DELETE FROM app_user WHERE school_id = p_school_id;
    DELETE FROM teacher WHERE school_id = p_school_id;
    DELETE FROM invoice WHERE school_id = p_school_id;
    DELETE FROM school_subscription WHERE school_id = p_school_id;
    DELETE FROM school WHERE id = p_school_id;
END;
$$;
