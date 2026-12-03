CREATE TABLE IF NOT EXISTS timetable_share (
    id          BIGSERIAL PRIMARY KEY,
    school_id   BIGINT NOT NULL REFERENCES school(id) ON DELETE CASCADE,
    version_id  BIGINT NOT NULL REFERENCES timetable_version(id) ON DELETE CASCADE,
    token       VARCHAR(64) NOT NULL UNIQUE,
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_by  BIGINT REFERENCES app_user(id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at  TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_timetable_share_active_version
    ON timetable_share (school_id, version_id)
    WHERE active = TRUE;

ALTER TABLE timetable_share ENABLE ROW LEVEL SECURITY;
ALTER TABLE timetable_share FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS tenant_isolation ON timetable_share;
CREATE POLICY tenant_isolation ON timetable_share
    USING (school_id = (NULLIF(current_setting('app.school_id', true), ''))::bigint)
    WITH CHECK (school_id = (NULLIF(current_setting('app.school_id', true), ''))::bigint);

CREATE OR REPLACE FUNCTION resolve_active_timetable_share(p_token VARCHAR)
RETURNS TABLE(share_id BIGINT, school_id BIGINT, version_id BIGINT)
LANGUAGE SQL
SECURITY DEFINER
AS $$
    SELECT ts.id, ts.school_id, ts.version_id
    FROM timetable_share ts
    JOIN timetable_version tv ON tv.id = ts.version_id
    WHERE ts.token = p_token
      AND ts.active = TRUE
      AND ts.revoked_at IS NULL
      AND tv.status = 'PUBLISHED'::version_status
    LIMIT 1;
$$;
