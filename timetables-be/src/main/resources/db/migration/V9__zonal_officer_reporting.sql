-- =====================================================================
-- V9: Read-Only Zonal & Provincial Reporting Role, Scope Assignments & Views
-- =====================================================================

-- 1. Update app_user CHECK constraint so both PLATFORM_ADMIN and ZONAL_OFFICER have school_id IS NULL
DO $$
DECLARE
    chk_name text;
BEGIN
    FOR chk_name IN
        SELECT con.conname
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        WHERE rel.relname = 'app_user'
          AND con.contype = 'c'
          AND pg_get_constraintdef(con.oid) ILIKE '%PLATFORM_ADMIN%'
    LOOP
        EXECUTE format('ALTER TABLE app_user DROP CONSTRAINT %I', chk_name);
    END LOOP;
END $$;

ALTER TABLE app_user
    ADD CONSTRAINT chk_app_user_role_school_id
    CHECK ((role IN ('PLATFORM_ADMIN', 'ZONAL_OFFICER')) = (school_id IS NULL));

-- 2. Officer assignment tables (explicit schools OR zone/province scope)
CREATE TABLE IF NOT EXISTS officer_school_assignment (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    school_id  BIGINT NOT NULL REFERENCES school(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, school_id)
);

CREATE INDEX IF NOT EXISTS idx_officer_school_user ON officer_school_assignment (user_id);

CREATE TABLE IF NOT EXISTS officer_region_assignment (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    province   VARCHAR(50),
    zone       VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (province IS NOT NULL OR zone IS NOT NULL)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_officer_region_scope
    ON officer_region_assignment (user_id, COALESCE(LOWER(TRIM(province)), ''), COALESCE(LOWER(TRIM(zone)), ''));

-- 3. Update purge_school_data to clean officer_school_assignment cleanly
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
    DELETE FROM password_setup_token WHERE user_id IN (SELECT id FROM app_user WHERE school_id = p_school_id);
    DELETE FROM audit_log WHERE school_id = p_school_id;
    DELETE FROM app_user WHERE school_id = p_school_id;
    DELETE FROM teacher WHERE school_id = p_school_id;
    DELETE FROM invoice WHERE school_id = p_school_id;
    DELETE FROM school_subscription WHERE school_id = p_school_id;
    DELETE FROM school WHERE id = p_school_id;
END;
$$;

-- 4. Database view exposing strictly aggregate school-level metrics (NO teacher PII)
CREATE OR REPLACE VIEW v_zonal_school_summary AS
SELECT
    s.id AS school_id,
    s.census_no,
    s.name AS school_name,
    s.type::TEXT AS school_type,
    s.province,
    s.zone,
    s.district,
    s.active,
    COALESCE((SELECT COUNT(*) FROM teacher t WHERE t.school_id = s.id AND t.active = TRUE), 0)::BIGINT AS teacher_count,
    COALESCE((SELECT COUNT(*) FROM class_group c WHERE c.school_id = s.id), 0)::BIGINT AS class_count,
    CASE
        WHEN EXISTS (SELECT 1 FROM timetable_version tv WHERE tv.school_id = s.id AND tv.status = 'PUBLISHED') THEN 'PUBLISHED'
        WHEN EXISTS (SELECT 1 FROM timetable_version tv WHERE tv.school_id = s.id AND tv.status = 'DRAFT') THEN 'DRAFT'
        ELSE 'NONE'
    END AS timetable_status,
    COALESCE(load_stats.avg_load, 0.0)::DOUBLE PRECISION AS avg_teacher_load,
    COALESCE(load_stats.max_load, 0)::INTEGER AS max_teacher_load,
    COALESCE((
        SELECT COUNT(*)
        FROM teacher t
        WHERE t.school_id = s.id
          AND t.active = TRUE
          AND NOT EXISTS (SELECT 1 FROM lesson l WHERE l.school_id = s.id AND l.teacher_id = t.id)
    ), 0)::BIGINT AS teachers_no_lessons_count,
    COALESCE((
        SELECT COUNT(*)
        FROM subject subj
        WHERE subj.school_id = s.id
          AND NOT EXISTS (
              SELECT 1
              FROM teacher_subject ts
              JOIN teacher t ON t.id = ts.teacher_id
              WHERE ts.subject_id = subj.id
                AND t.school_id = s.id
                AND t.active = TRUE
          )
    ), 0)::BIGINT AS subject_coverage_gap_count,
    COALESCE((
        SELECT COUNT(*)
        FROM substitution sub
        WHERE sub.school_id = s.id AND sub.outcome = 'ASSIGNED'
    ), 0)::BIGINT AS substitution_count,
    GREATEST(
        s.created_at,
        (SELECT MAX(u.last_login_at) FROM app_user u WHERE u.school_id = s.id),
        (SELECT MAX(tv.created_at) FROM timetable_version tv WHERE tv.school_id = s.id),
        (SELECT MAX(al.created_at) FROM audit_log al WHERE al.school_id = s.id)
    ) AS last_activity_at
FROM school s
LEFT JOIN LATERAL (
    SELECT
        ROUND(COALESCE(AVG(per_teacher.cnt), 0)::numeric, 2)::DOUBLE PRECISION AS avg_load,
        COALESCE(MAX(per_teacher.cnt), 0)::INTEGER AS max_load
    FROM (
        SELECT
            t.id,
            (
                SELECT COUNT(*)
                FROM timetable_entry te
                JOIN lesson l ON l.id = te.lesson_id
                WHERE te.version_id = active_tv.id
                  AND l.teacher_id = t.id
            ) AS cnt
        FROM teacher t
        CROSS JOIN LATERAL (
            SELECT tv.id
            FROM timetable_version tv
            WHERE tv.school_id = s.id AND tv.status IN ('PUBLISHED', 'DRAFT')
            ORDER BY (tv.status = 'PUBLISHED') DESC, tv.published_at DESC NULLS LAST, tv.created_at DESC
            LIMIT 1
        ) active_tv
        WHERE t.school_id = s.id AND t.active = TRUE
    ) per_teacher
) load_stats ON TRUE
WHERE s.deleted_at IS NULL;

-- 5. Scope-enforcing helper and SECURITY DEFINER query functions for ZONAL_OFFICER
CREATE OR REPLACE FUNCTION is_school_assigned_to_officer(p_school_id BIGINT, p_user_id BIGINT)
RETURNS BOOLEAN
LANGUAGE SQL
STABLE
SECURITY DEFINER
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM app_user u
        JOIN school s ON s.id = p_school_id
        WHERE u.id = p_user_id
          AND u.role = 'ZONAL_OFFICER'
          AND u.active = TRUE
          AND s.deleted_at IS NULL
          AND (
              EXISTS (
                  SELECT 1 FROM officer_school_assignment osa
                  WHERE osa.user_id = u.id AND osa.school_id = s.id
              )
              OR EXISTS (
                  SELECT 1 FROM officer_region_assignment ora
                  WHERE ora.user_id = u.id
                    AND (ora.province IS NULL OR LOWER(TRIM(ora.province)) = LOWER(TRIM(COALESCE(s.province, ''))))
                    AND (ora.zone IS NULL OR LOWER(TRIM(ora.zone)) = LOWER(TRIM(COALESCE(s.zone, ''))))
              )
          )
    );
$$;

CREATE OR REPLACE FUNCTION get_zonal_school_summaries(p_user_id BIGINT)
RETURNS TABLE(
    school_id BIGINT,
    census_no VARCHAR,
    school_name VARCHAR,
    school_type TEXT,
    province VARCHAR,
    zone VARCHAR,
    district VARCHAR,
    active BOOLEAN,
    teacher_count BIGINT,
    class_count BIGINT,
    timetable_status TEXT,
    avg_teacher_load DOUBLE PRECISION,
    max_teacher_load INTEGER,
    teachers_no_lessons_count BIGINT,
    subject_coverage_gap_count BIGINT,
    substitution_count BIGINT,
    last_activity_at TIMESTAMPTZ
)
LANGUAGE SQL
STABLE
SECURITY DEFINER
AS $$
    SELECT v.*
    FROM v_zonal_school_summary v
    WHERE is_school_assigned_to_officer(v.school_id, p_user_id)
    ORDER BY COALESCE(v.zone, ''), COALESCE(v.district, ''), v.school_name;
$$;

CREATE OR REPLACE FUNCTION get_zonal_subject_coverage_gaps(p_user_id BIGINT, p_school_id BIGINT)
RETURNS TABLE(
    school_id BIGINT,
    subject_code VARCHAR,
    subject_name_en VARCHAR
)
LANGUAGE SQL
STABLE
SECURITY DEFINER
AS $$
    SELECT
        subj.school_id,
        subj.code AS subject_code,
        subj.name_en AS subject_name_en
    FROM subject subj
    WHERE subj.school_id = p_school_id
      AND is_school_assigned_to_officer(subj.school_id, p_user_id)
      AND NOT EXISTS (
          SELECT 1
          FROM teacher_subject ts
          JOIN teacher t ON t.id = ts.teacher_id
          WHERE ts.subject_id = subj.id
            AND t.school_id = subj.school_id
            AND t.active = TRUE
      )
    ORDER BY subj.code;
$$;
