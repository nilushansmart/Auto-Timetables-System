-- =====================================================================
-- V7: Substitution Management, Absence Period Controls & Notifications
-- =====================================================================

-- Outcome enum for substitution assignments
CREATE TYPE substitution_outcome AS ENUM ('ASSIGNED', 'FREE_PERIOD', 'MERGE_CLASSES');

-- Extend teacher_absence for full-day vs period-specific tracking
ALTER TABLE teacher_absence
    ADD COLUMN full_day    BOOLEAN     NOT NULL DEFAULT TRUE,
    ADD COLUMN period_nos  JSONB,
    ADD COLUMN created_by  BIGINT      REFERENCES app_user(id),
    ADD COLUMN created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN updated_at  TIMESTAMPTZ NOT NULL DEFAULT now();

CREATE INDEX idx_teacher_absence_school_date ON teacher_absence (school_id, absent_date);

-- Extend substitution for outcome support (free period / merge classes) and audit fields
ALTER TABLE substitution
    ALTER COLUMN substitute_teacher_id DROP NOT NULL,
    ADD COLUMN outcome               substitution_outcome NOT NULL DEFAULT 'ASSIGNED',
    ADD COLUMN merged_into_entry_id  BIGINT               REFERENCES timetable_entry(id),
    ADD COLUMN notes                 VARCHAR(300),
    ADD COLUMN assigned_by           BIGINT               REFERENCES app_user(id),
    ADD COLUMN assigned_at           TIMESTAMPTZ          NOT NULL DEFAULT now(),
    ADD COLUMN updated_at            TIMESTAMPTZ          NOT NULL DEFAULT now(),
    ADD CONSTRAINT chk_substitution_outcome_teacher CHECK (
        (outcome = 'ASSIGNED' AND substitute_teacher_id IS NOT NULL) OR
        (outcome IN ('FREE_PERIOD', 'MERGE_CLASSES') AND substitute_teacher_id IS NULL)
    );

CREATE INDEX idx_substitution_school_teacher ON substitution (school_id, substitute_teacher_id);

-- In-app notifications table (with RLS tenant isolation)
CREATE TABLE notification (
    id                    BIGSERIAL PRIMARY KEY,
    school_id             BIGINT       NOT NULL REFERENCES school(id),
    recipient_user_id     BIGINT       REFERENCES app_user(id),
    recipient_teacher_id  BIGINT       REFERENCES teacher(id),
    type                  VARCHAR(50)  NOT NULL,
    channel               VARCHAR(20)  NOT NULL DEFAULT 'IN_APP',
    title                 VARCHAR(200) NOT NULL,
    message               TEXT         NOT NULL,
    reference_entity      VARCHAR(50),
    reference_id          BIGINT,
    is_read               BOOLEAN      NOT NULL DEFAULT FALSE,
    read_at               TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_notification_user    ON notification (school_id, recipient_user_id, is_read, created_at DESC);
CREATE INDEX idx_notification_teacher ON notification (school_id, recipient_teacher_id, created_at DESC);

ALTER TABLE notification ENABLE ROW LEVEL SECURITY;
ALTER TABLE notification FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON notification
    FOR ALL
    USING (school_id = current_setting('app.school_id', true)::BIGINT)
    WITH CHECK (school_id = current_setting('app.school_id', true)::BIGINT);

-- Update PDPA school purge function to include notification rows cleanly
CREATE OR REPLACE FUNCTION purge_school_data(p_school_id BIGINT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
AS $$
BEGIN
    PERFORM set_config('app.school_id', p_school_id::TEXT, true);
    PERFORM set_config('app.platform_admin', 'true', true);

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
