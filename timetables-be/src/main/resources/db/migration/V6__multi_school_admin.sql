-- =====================================================================
-- Multi-School Platform Administration, Templates, Billing & PDPA Lifecycle
-- V6__multi_school_admin.sql
-- =====================================================================

-- ---------- ENUMS ----------
CREATE TYPE subscription_status AS ENUM ('TRIAL', 'ACTIVE', 'EXPIRED', 'CANCELLED');
CREATE TYPE invoice_status      AS ENUM ('PENDING', 'PAID', 'VOID', 'FAILED');
CREATE TYPE billing_cycle       AS ENUM ('MONTHLY', 'ANNUAL');

-- ---------- SCHOOL LIFECYCLE COLUMNS ----------
ALTER TABLE school
    ADD COLUMN IF NOT EXISTS deactivated_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS deleted_at     TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS purge_after    TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_school_deleted_purge
    ON school (deleted_at, purge_after)
    WHERE deleted_at IS NOT NULL;

-- ---------- SUBSCRIPTION PLANS (global catalog) ----------
CREATE TABLE IF NOT EXISTS subscription_plan (
    id            BIGSERIAL PRIMARY KEY,
    code          VARCHAR(40)  NOT NULL UNIQUE,
    name          VARCHAR(100) NOT NULL,
    description   VARCHAR(300),
    price_lkr     NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    billing_cycle billing_cycle NOT NULL DEFAULT 'MONTHLY',
    max_teachers  INTEGER NOT NULL DEFAULT 60,
    max_classes   INTEGER NOT NULL DEFAULT 40,
    active        BOOLEAN NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------- SCHOOL SUBSCRIPTIONS (tenant-isolated with RLS) ----------
CREATE TABLE IF NOT EXISTS school_subscription (
    id         BIGSERIAL PRIMARY KEY,
    school_id  BIGINT NOT NULL REFERENCES school(id),
    plan_id    BIGINT NOT NULL REFERENCES subscription_plan(id),
    status     subscription_status NOT NULL DEFAULT 'TRIAL',
    starts_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    auto_renew BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (school_id, id)
);

CREATE INDEX IF NOT EXISTS idx_school_sub_school
    ON school_subscription (school_id, expires_at DESC);

ALTER TABLE school_subscription ENABLE ROW LEVEL SECURITY;
ALTER TABLE school_subscription FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation ON school_subscription;
CREATE POLICY tenant_isolation ON school_subscription
    FOR ALL
    USING (
        school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
        OR current_setting('app.platform_admin', true) = 'true'
    )
    WITH CHECK (
        school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
        OR current_setting('app.platform_admin', true) = 'true'
    );

-- ---------- INVOICES (tenant-isolated with RLS) ----------
CREATE TABLE IF NOT EXISTS invoice (
    id                 BIGSERIAL PRIMARY KEY,
    school_id          BIGINT NOT NULL REFERENCES school(id),
    subscription_id    BIGINT REFERENCES school_subscription(id),
    invoice_no         VARCHAR(50) NOT NULL UNIQUE,
    period_start       DATE NOT NULL,
    period_end         DATE NOT NULL,
    amount_lkr         NUMERIC(12, 2) NOT NULL,
    status             invoice_status NOT NULL DEFAULT 'PENDING',
    provider           VARCHAR(40) NOT NULL DEFAULT 'MANUAL_STUB',
    provider_reference VARCHAR(120),
    due_date           DATE NOT NULL,
    paid_at            TIMESTAMPTZ,
    notes              VARCHAR(500),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_invoice_school_created
    ON invoice (school_id, created_at DESC);

ALTER TABLE invoice ENABLE ROW LEVEL SECURITY;
ALTER TABLE invoice FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation ON invoice;
CREATE POLICY tenant_isolation ON invoice
    FOR ALL
    USING (
        school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
        OR current_setting('app.platform_admin', true) = 'true'
    )
    WITH CHECK (
        school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
        OR current_setting('app.platform_admin', true) = 'true'
    );

-- ---------- SCHOOL TEMPLATES (global lookup by school type) ----------
CREATE TABLE IF NOT EXISTS school_template (
    id                      BIGSERIAL PRIMARY KEY,
    code                    VARCHAR(40)  NOT NULL UNIQUE,
    name                    VARCHAR(120) NOT NULL,
    school_type             school_type  NOT NULL,
    description             VARCHAR(400),
    time_grid_json          JSONB NOT NULL,
    grades_json             JSONB NOT NULL,
    streams_json            JSONB NOT NULL,
    mediums_json            JSONB NOT NULL,
    subjects_json           JSONB NOT NULL,
    constraint_weights_json JSONB NOT NULL,
    active                  BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------- ONE-TIME PASSWORD SETUP TOKENS ----------
CREATE TABLE IF NOT EXISTS password_setup_token (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token      VARCHAR(128) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------- AUDIT LOG RLS UPDATE (tenant isolation + platform audit) ----------
DROP POLICY IF EXISTS tenant_isolation ON audit_log;
CREATE POLICY tenant_isolation ON audit_log
    FOR ALL
    USING (
        school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
        OR current_setting('app.platform_admin', true) = 'true'
    )
    WITH CHECK (
        school_id = NULLIF(current_setting('app.school_id', true), '')::BIGINT
        OR current_setting('app.platform_admin', true) = 'true'
    );

-- ---------- SECURITY DEFINER HELPERS ----------
-- Strictly aggregate counts & timestamps; exposes NO teacher/user personal data
CREATE OR REPLACE FUNCTION get_platform_school_usage_stats()
RETURNS TABLE(
    school_id BIGINT,
    teacher_count BIGINT,
    class_count BIGINT,
    last_login_at TIMESTAMPTZ,
    last_timetable_generated_at TIMESTAMPTZ
)
LANGUAGE SQL
SECURITY DEFINER
AS $$
    SELECT
        s.id AS school_id,
        COALESCE((SELECT COUNT(*) FROM teacher t WHERE t.school_id = s.id AND t.active = TRUE), 0) AS teacher_count,
        COALESCE((SELECT COUNT(*) FROM class_group c WHERE c.school_id = s.id), 0) AS class_count,
        (SELECT MAX(u.last_login_at) FROM app_user u WHERE u.school_id = s.id) AS last_login_at,
        (SELECT MAX(tv.created_at) FROM timetable_version tv WHERE tv.school_id = s.id) AS last_timetable_generated_at
    FROM school s;
$$;

-- Cascades PDPA permanent deletion of an expired soft-deleted school in FK-safe order
CREATE OR REPLACE FUNCTION purge_school_data(p_school_id BIGINT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
AS $$
BEGIN
    PERFORM set_config('app.school_id', p_school_id::TEXT, true);
    PERFORM set_config('app.platform_admin', 'true', true);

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

-- ---------- SEED PLATFORM ADMIN USER (password: admin123) ----------
INSERT INTO app_user (school_id, teacher_id, email, password_hash, full_name, role, active)
VALUES (
    NULL,
    NULL,
    'platform@smarttimetables.lk',
    '$2a$10$hM6YSTX/A2gEG3E5QThXxu/jhdErwrF2sXQmcxvTCLUA5zPKSNIiK',
    'Platform Super Administrator',
    'PLATFORM_ADMIN',
    TRUE
)
ON CONFLICT (email) DO NOTHING;

-- ---------- SEED SUBSCRIPTION PLANS ----------
INSERT INTO subscription_plan (code, name, description, price_lkr, billing_cycle, max_teachers, max_classes, active)
VALUES
    ('FREE_TRIAL', 'Trial Plan', '30-day evaluation plan for pilot schools', 0.00, 'MONTHLY', 40, 25, TRUE),
    ('STANDARD', 'Standard School Plan', 'Full multi-language timetabling for up to 75 teachers and 45 classes', 15000.00, 'MONTHLY', 75, 45, TRUE),
    ('PREMIUM', 'National / Enterprise Plan', 'Unlimited classes, multi-worker priority solving and full PDPA export tools', 35000.00, 'MONTHLY', 300, 150, TRUE)
ON CONFLICT (code) DO NOTHING;

-- ---------- SEED 5 SCHOOL SETUP TEMPLATES ----------
INSERT INTO school_template (
    code, name, school_type, description,
    time_grid_json, grades_json, streams_json, mediums_json, subjects_json, constraint_weights_json
)
VALUES
(
    'GOV_1AB_STANDARD',
    'Government 1AB National / Provincial School (Grades 1-13, All Streams)',
    'GOV_1AB',
    'Standard 8-period weekly schedule with A/L Science, Commerce, Arts & Technology streams across SI/TA/EN mediums.',
    '[
      {"periodNo":1,"startTime":"07:50","endTime":"08:30","slotType":"TEACHING"},
      {"periodNo":2,"startTime":"08:30","endTime":"09:10","slotType":"TEACHING"},
      {"periodNo":3,"startTime":"09:10","endTime":"09:50","slotType":"TEACHING"},
      {"periodNo":4,"startTime":"09:50","endTime":"10:30","slotType":"TEACHING"},
      {"periodNo":5,"startTime":"10:30","endTime":"10:50","slotType":"INTERVAL"},
      {"periodNo":6,"startTime":"10:50","endTime":"11:30","slotType":"TEACHING"},
      {"periodNo":7,"startTime":"11:30","endTime":"12:10","slotType":"TEACHING"},
      {"periodNo":8,"startTime":"12:10","endTime":"12:50","slotType":"TEACHING"},
      {"periodNo":9,"startTime":"12:50","endTime":"13:30","slotType":"TEACHING"}
    ]'::jsonb,
    '[
      {"gradeNo":1,"level":"PRIMARY"},{"gradeNo":2,"level":"PRIMARY"},{"gradeNo":3,"level":"PRIMARY"},{"gradeNo":4,"level":"PRIMARY"},{"gradeNo":5,"level":"PRIMARY"},
      {"gradeNo":6,"level":"JUNIOR_SECONDARY"},{"gradeNo":7,"level":"JUNIOR_SECONDARY"},{"gradeNo":8,"level":"JUNIOR_SECONDARY"},{"gradeNo":9,"level":"JUNIOR_SECONDARY"},
      {"gradeNo":10,"level":"OL"},{"gradeNo":11,"level":"OL"},
      {"gradeNo":12,"level":"AL"},{"gradeNo":13,"level":"AL"}
    ]'::jsonb,
    '["Science","Commerce","Arts","Technology"]'::jsonb,
    '["SI","TA","EN"]'::jsonb,
    '[
      {"code":"MATH","nameEn":"Mathematics","nameSi":"ගණිතය","nameTa":"கணிதம்","isReligion":false,"isPractical":false},
      {"code":"SIN","nameEn":"Sinhala Language","nameSi":"සිංහල භාෂාව","nameTa":"சிங்களம்","isReligion":false,"isPractical":false},
      {"code":"TAM","nameEn":"Tamil Language","nameSi":"දෙමළ භාෂාව","nameTa":"தமிழ் மொழி","isReligion":false,"isPractical":false},
      {"code":"ENG","nameEn":"English Language","nameSi":"ඉංග්‍රීසි","nameTa":"ஆங்கிலம்","isReligion":false,"isPractical":false},
      {"code":"SCI","nameEn":"Science","nameSi":"විද්‍යාව","nameTa":"அறிவியல்","isReligion":false,"isPractical":true},
      {"code":"HIS","nameEn":"History","nameSi":"ඉතිහාසය","nameTa":"வரலாறு","isReligion":false,"isPractical":false},
      {"code":"CIV","nameEn":"Civic Education","nameSi":"පුරවැසි අධ්‍යාපනය","nameTa":"குடியறிவு","isReligion":false,"isPractical":false},
      {"code":"BUD","nameEn":"Buddhism","nameSi":"බුද්ධ ධර්මය","nameTa":"பௌத்தம்","isReligion":true,"isPractical":false},
      {"code":"CAT","nameEn":"Catholicism","nameSi":"කතෝලික ධර්මය","nameTa":"கத்தோலிக்கம்","isReligion":true,"isPractical":false},
      {"code":"ISL","nameEn":"Islam","nameSi":"ඉස්ලාම් ධර්මය","nameTa":"இஸ்லாம்","isReligion":true,"isPractical":false},
      {"code":"ICT","nameEn":"ICT","nameSi":"තොරතුරු තාක්ෂණය","nameTa":"தகவல் தொழில்நுட்பம்","isReligion":false,"isPractical":true},
      {"code":"PHY","nameEn":"Physics","nameSi":"භෞතික විද්‍යාව","nameTa":"இயற்பியல்","isReligion":false,"isPractical":true},
      {"code":"CHE","nameEn":"Chemistry","nameSi":"රසායන විද්‍යාව","nameTa":"வேதியியல்","isReligion":false,"isPractical":true},
      {"code":"BIO","nameEn":"Biology","nameSi":"ජීව විද්‍යාව","nameTa":"உயிரியல்","isReligion":false,"isPractical":true},
      {"code":"ECON","nameEn":"Economics","nameSi":"ආර්ථික විද්‍යාව","nameTa":"பொருளியல்","isReligion":false,"isPractical":false},
      {"code":"COM","nameEn":"Business & Accounting","nameSi":"ව්‍යාපාර හා ගිණුම්කරණය","nameTa":"வணிகமும் கணக்கியலும்","isReligion":false,"isPractical":false},
      {"code":"ART","nameEn":"Art","nameSi":"චිත්‍ර","nameTa":"ஓவியம்","isReligion":false,"isPractical":true}
    ]'::jsonb,
    '[
      {"constraintCode":"SUBJECT_MAX_PER_DAY","isHard":false,"weight":10,"enabled":true},
      {"constraintCode":"HEAVY_SUBJECT_LAST_PERIOD","isHard":false,"weight":5,"enabled":true},
      {"constraintCode":"TEACHER_MINIMIZE_GAPS","isHard":false,"weight":3,"enabled":true},
      {"constraintCode":"TEACHER_BALANCE_LOAD","isHard":false,"weight":2,"enabled":true},
      {"constraintCode":"TEACHER_PREFERRED_SLOT","isHard":false,"weight":4,"enabled":true},
      {"constraintCode":"CLASS_TEACHER_FIRST_PERIOD","isHard":false,"weight":5,"enabled":true},
      {"constraintCode":"AVOID_SAME_SUBJECT_TWICE_DAY","isHard":false,"weight":8,"enabled":true}
    ]'::jsonb
),
(
    'GOV_1C_STANDARD',
    'Government 1C School (Grades 1-13, Commerce & Arts A/L)',
    'GOV_1C',
    'Standard 8-period schedule for Type 1C schools offering up to A/L Commerce and Arts.',
    '[
      {"periodNo":1,"startTime":"07:50","endTime":"08:30","slotType":"TEACHING"},
      {"periodNo":2,"startTime":"08:30","endTime":"09:10","slotType":"TEACHING"},
      {"periodNo":3,"startTime":"09:10","endTime":"09:50","slotType":"TEACHING"},
      {"periodNo":4,"startTime":"09:50","endTime":"10:30","slotType":"TEACHING"},
      {"periodNo":5,"startTime":"10:30","endTime":"10:50","slotType":"INTERVAL"},
      {"periodNo":6,"startTime":"10:50","endTime":"11:30","slotType":"TEACHING"},
      {"periodNo":7,"startTime":"11:30","endTime":"12:10","slotType":"TEACHING"},
      {"periodNo":8,"startTime":"12:10","endTime":"12:50","slotType":"TEACHING"},
      {"periodNo":9,"startTime":"12:50","endTime":"13:30","slotType":"TEACHING"}
    ]'::jsonb,
    '[
      {"gradeNo":1,"level":"PRIMARY"},{"gradeNo":2,"level":"PRIMARY"},{"gradeNo":3,"level":"PRIMARY"},{"gradeNo":4,"level":"PRIMARY"},{"gradeNo":5,"level":"PRIMARY"},
      {"gradeNo":6,"level":"JUNIOR_SECONDARY"},{"gradeNo":7,"level":"JUNIOR_SECONDARY"},{"gradeNo":8,"level":"JUNIOR_SECONDARY"},{"gradeNo":9,"level":"JUNIOR_SECONDARY"},
      {"gradeNo":10,"level":"OL"},{"gradeNo":11,"level":"OL"},
      {"gradeNo":12,"level":"AL"},{"gradeNo":13,"level":"AL"}
    ]'::jsonb,
    '["Commerce","Arts"]'::jsonb,
    '["SI","TA"]'::jsonb,
    '[
      {"code":"MATH","nameEn":"Mathematics","nameSi":"ගණිතය","nameTa":"கணிதம்","isReligion":false,"isPractical":false},
      {"code":"SIN","nameEn":"Sinhala Language","nameSi":"සිංහල භාෂාව","nameTa":"சிங்களம்","isReligion":false,"isPractical":false},
      {"code":"TAM","nameEn":"Tamil Language","nameSi":"දෙමළ භාෂාව","nameTa":"தமிழ் மொழி","isReligion":false,"isPractical":false},
      {"code":"ENG","nameEn":"English Language","nameSi":"ඉංග්‍රීසි","nameTa":"ஆங்கிலம்","isReligion":false,"isPractical":false},
      {"code":"SCI","nameEn":"Science","nameSi":"විද්‍යාව","nameTa":"அறிவியல்","isReligion":false,"isPractical":true},
      {"code":"HIS","nameEn":"History","nameSi":"ඉතිහාසය","nameTa":"வரலாறு","isReligion":false,"isPractical":false},
      {"code":"BUD","nameEn":"Buddhism","nameSi":"බුද්ධ ධර්මය","nameTa":"பௌத்தம்","isReligion":true,"isPractical":false},
      {"code":"CAT","nameEn":"Catholicism","nameSi":"කතෝලික ධර්මය","nameTa":"கத்தோலிக்கம்","isReligion":true,"isPractical":false},
      {"code":"ISL","nameEn":"Islam","nameSi":"ඉස්ලාම් ධර්මය","nameTa":"இஸ்லாம்","isReligion":true,"isPractical":false},
      {"code":"ECON","nameEn":"Economics","nameSi":"ආර්ථික විද්‍යාව","nameTa":"பொருளியல்","isReligion":false,"isPractical":false},
      {"code":"COM","nameEn":"Commerce","nameSi":"වාණිජ්‍යය","nameTa":"வணிகம்","isReligion":false,"isPractical":false},
      {"code":"GEO","nameEn":"Geography","nameSi":"භූගෝල විද්‍යාව","nameTa":"புவியியல்","isReligion":false,"isPractical":false}
    ]'::jsonb,
    '[
      {"constraintCode":"SUBJECT_MAX_PER_DAY","isHard":false,"weight":10,"enabled":true},
      {"constraintCode":"HEAVY_SUBJECT_LAST_PERIOD","isHard":false,"weight":5,"enabled":true},
      {"constraintCode":"TEACHER_MINIMIZE_GAPS","isHard":false,"weight":3,"enabled":true},
      {"constraintCode":"TEACHER_BALANCE_LOAD","isHard":false,"weight":2,"enabled":true},
      {"constraintCode":"TEACHER_PREFERRED_SLOT","isHard":false,"weight":4,"enabled":true},
      {"constraintCode":"CLASS_TEACHER_FIRST_PERIOD","isHard":false,"weight":5,"enabled":true},
      {"constraintCode":"AVOID_SAME_SUBJECT_TWICE_DAY","isHard":false,"weight":8,"enabled":true}
    ]'::jsonb
),
(
    'GOV_TYPE2_STANDARD',
    'Government Type 2 School (Grades 1-11, up to O/L)',
    'GOV_TYPE2',
    'Standard 8-period weekly schedule covering Primary, Junior Secondary and O/L grades without A/L streams.',
    '[
      {"periodNo":1,"startTime":"07:50","endTime":"08:30","slotType":"TEACHING"},
      {"periodNo":2,"startTime":"08:30","endTime":"09:10","slotType":"TEACHING"},
      {"periodNo":3,"startTime":"09:10","endTime":"09:50","slotType":"TEACHING"},
      {"periodNo":4,"startTime":"09:50","endTime":"10:30","slotType":"TEACHING"},
      {"periodNo":5,"startTime":"10:30","endTime":"10:50","slotType":"INTERVAL"},
      {"periodNo":6,"startTime":"10:50","endTime":"11:30","slotType":"TEACHING"},
      {"periodNo":7,"startTime":"11:30","endTime":"12:10","slotType":"TEACHING"},
      {"periodNo":8,"startTime":"12:10","endTime":"12:50","slotType":"TEACHING"},
      {"periodNo":9,"startTime":"12:50","endTime":"13:30","slotType":"TEACHING"}
    ]'::jsonb,
    '[
      {"gradeNo":1,"level":"PRIMARY"},{"gradeNo":2,"level":"PRIMARY"},{"gradeNo":3,"level":"PRIMARY"},{"gradeNo":4,"level":"PRIMARY"},{"gradeNo":5,"level":"PRIMARY"},
      {"gradeNo":6,"level":"JUNIOR_SECONDARY"},{"gradeNo":7,"level":"JUNIOR_SECONDARY"},{"gradeNo":8,"level":"JUNIOR_SECONDARY"},{"gradeNo":9,"level":"JUNIOR_SECONDARY"},
      {"gradeNo":10,"level":"OL"},{"gradeNo":11,"level":"OL"}
    ]'::jsonb,
    '[]'::jsonb,
    '["SI","TA"]'::jsonb,
    '[
      {"code":"MATH","nameEn":"Mathematics","nameSi":"ගණිතය","nameTa":"கணிதம்","isReligion":false,"isPractical":false},
      {"code":"SIN","nameEn":"Sinhala Language","nameSi":"සිංහල භාෂාව","nameTa":"சிங்களம்","isReligion":false,"isPractical":false},
      {"code":"TAM","nameEn":"Tamil Language","nameSi":"දෙමළ භාෂාව","nameTa":"தமிழ் மொழி","isReligion":false,"isPractical":false},
      {"code":"ENG","nameEn":"English Language","nameSi":"ඉංග්‍රීසි","nameTa":"ஆங்கிலம்","isReligion":false,"isPractical":false},
      {"code":"SCI","nameEn":"Science","nameSi":"විද්‍යාව","nameTa":"அறிவியல்","isReligion":false,"isPractical":true},
      {"code":"HIS","nameEn":"History","nameSi":"ඉතිහාසය","nameTa":"வரலாறு","isReligion":false,"isPractical":false},
      {"code":"BUD","nameEn":"Buddhism","nameSi":"බුද්ධ ධර්මය","nameTa":"பௌத்தம்","isReligion":true,"isPractical":false},
      {"code":"CAT","nameEn":"Catholicism","nameSi":"කතෝලික ධර්මය","nameTa":"கத்தோலிக்கம்","isReligion":true,"isPractical":false},
      {"code":"ISL","nameEn":"Islam","nameSi":"ඉස්ලාම් ධර්මය","nameTa":"இஸ்லாம்","isReligion":true,"isPractical":false},
      {"code":"COM","nameEn":"Commerce","nameSi":"වාණිජ්‍යය","nameTa":"வணிகம்","isReligion":false,"isPractical":false},
      {"code":"ART","nameEn":"Art","nameSi":"චිත්‍ර","nameTa":"ஓவியம்","isReligion":false,"isPractical":true}
    ]'::jsonb,
    '[
      {"constraintCode":"SUBJECT_MAX_PER_DAY","isHard":false,"weight":10,"enabled":true},
      {"constraintCode":"HEAVY_SUBJECT_LAST_PERIOD","isHard":false,"weight":5,"enabled":true},
      {"constraintCode":"TEACHER_MINIMIZE_GAPS","isHard":false,"weight":3,"enabled":true},
      {"constraintCode":"TEACHER_BALANCE_LOAD","isHard":false,"weight":2,"enabled":true},
      {"constraintCode":"TEACHER_PREFERRED_SLOT","isHard":false,"weight":4,"enabled":true},
      {"constraintCode":"CLASS_TEACHER_FIRST_PERIOD","isHard":false,"weight":6,"enabled":true},
      {"constraintCode":"AVOID_SAME_SUBJECT_TWICE_DAY","isHard":false,"weight":8,"enabled":true}
    ]'::jsonb
),
(
    'GOV_TYPE3_PRIMARY',
    'Government Type 3 Primary School (Grades 1-5)',
    'GOV_TYPE3',
    '6-period primary school day structure tailored for Grades 1-5.',
    '[
      {"periodNo":1,"startTime":"07:50","endTime":"08:30","slotType":"TEACHING"},
      {"periodNo":2,"startTime":"08:30","endTime":"09:10","slotType":"TEACHING"},
      {"periodNo":3,"startTime":"09:10","endTime":"09:50","slotType":"TEACHING"},
      {"periodNo":4,"startTime":"09:50","endTime":"10:15","slotType":"INTERVAL"},
      {"periodNo":5,"startTime":"10:15","endTime":"10:55","slotType":"TEACHING"},
      {"periodNo":6,"startTime":"10:55","endTime":"11:35","slotType":"TEACHING"},
      {"periodNo":7,"startTime":"11:35","endTime":"12:15","slotType":"TEACHING"}
    ]'::jsonb,
    '[
      {"gradeNo":1,"level":"PRIMARY"},{"gradeNo":2,"level":"PRIMARY"},{"gradeNo":3,"level":"PRIMARY"},{"gradeNo":4,"level":"PRIMARY"},{"gradeNo":5,"level":"PRIMARY"}
    ]'::jsonb,
    '[]'::jsonb,
    '["SI","TA"]'::jsonb,
    '[
      {"code":"MATH","nameEn":"Mathematics","nameSi":"ගණිතය","nameTa":"கணிதம்","isReligion":false,"isPractical":false},
      {"code":"SIN","nameEn":"First Language (Sinhala)","nameSi":"මව්බස (සිංහල)","nameTa":"முதல் மொழி (சிங்களம்)","isReligion":false,"isPractical":false},
      {"code":"TAM","nameEn":"First Language (Tamil)","nameSi":"මව්බස (දෙමළ)","nameTa":"முதல் மொழி (தமிழ்)","isReligion":false,"isPractical":false},
      {"code":"ENG","nameEn":"English","nameSi":"ඉංග්‍රීසි","nameTa":"ஆங்கிலம்","isReligion":false,"isPractical":false},
      {"code":"ENV","nameEn":"Environment Related Activities","nameSi":"පරිසරය ආශ්‍රිත ක්‍රියාකාරකම්","nameTa":"சுற்றாடல் சார்ந்த செயற்பாடுகள்","isReligion":false,"isPractical":true},
      {"code":"BUD","nameEn":"Buddhism","nameSi":"බුද්ධ ධර්මය","nameTa":"பௌத்தம்","isReligion":true,"isPractical":false},
      {"code":"CAT","nameEn":"Catholicism","nameSi":"කතෝලික ධර්මය","nameTa":"கத்தோலிக்கம்","isReligion":true,"isPractical":false},
      {"code":"ISL","nameEn":"Islam","nameSi":"ඉස්ලාම් ධර්මය","nameTa":"இஸ்லாம்","isReligion":true,"isPractical":false}
    ]'::jsonb,
    '[
      {"constraintCode":"SUBJECT_MAX_PER_DAY","isHard":false,"weight":8,"enabled":true},
      {"constraintCode":"HEAVY_SUBJECT_LAST_PERIOD","isHard":false,"weight":6,"enabled":true},
      {"constraintCode":"TEACHER_MINIMIZE_GAPS","isHard":false,"weight":2,"enabled":true},
      {"constraintCode":"TEACHER_BALANCE_LOAD","isHard":false,"weight":2,"enabled":true},
      {"constraintCode":"TEACHER_PREFERRED_SLOT","isHard":false,"weight":3,"enabled":true},
      {"constraintCode":"CLASS_TEACHER_FIRST_PERIOD","isHard":false,"weight":10,"enabled":true},
      {"constraintCode":"AVOID_SAME_SUBJECT_TWICE_DAY","isHard":false,"weight":8,"enabled":true}
    ]'::jsonb
),
(
    'PRIVATE_STANDARD',
    'Private / Semi-Government School (Grades 1-13, EN/SI/TA)',
    'PRIVATE',
    'Comprehensive 8-period schedule for private schools offering Grades 1-13 across English, Sinhala and Tamil mediums.',
    '[
      {"periodNo":1,"startTime":"07:45","endTime":"08:25","slotType":"TEACHING"},
      {"periodNo":2,"startTime":"08:25","endTime":"09:05","slotType":"TEACHING"},
      {"periodNo":3,"startTime":"09:05","endTime":"09:45","slotType":"TEACHING"},
      {"periodNo":4,"startTime":"09:45","endTime":"10:25","slotType":"TEACHING"},
      {"periodNo":5,"startTime":"10:25","endTime":"10:50","slotType":"INTERVAL"},
      {"periodNo":6,"startTime":"10:50","endTime":"11:30","slotType":"TEACHING"},
      {"periodNo":7,"startTime":"11:30","endTime":"12:10","slotType":"TEACHING"},
      {"periodNo":8,"startTime":"12:10","endTime":"12:50","slotType":"TEACHING"},
      {"periodNo":9,"startTime":"12:50","endTime":"13:30","slotType":"TEACHING"}
    ]'::jsonb,
    '[
      {"gradeNo":1,"level":"PRIMARY"},{"gradeNo":2,"level":"PRIMARY"},{"gradeNo":3,"level":"PRIMARY"},{"gradeNo":4,"level":"PRIMARY"},{"gradeNo":5,"level":"PRIMARY"},
      {"gradeNo":6,"level":"JUNIOR_SECONDARY"},{"gradeNo":7,"level":"JUNIOR_SECONDARY"},{"gradeNo":8,"level":"JUNIOR_SECONDARY"},{"gradeNo":9,"level":"JUNIOR_SECONDARY"},
      {"gradeNo":10,"level":"OL"},{"gradeNo":11,"level":"OL"},
      {"gradeNo":12,"level":"AL"},{"gradeNo":13,"level":"AL"}
    ]'::jsonb,
    '["Science","Commerce","Arts","Technology"]'::jsonb,
    '["EN","SI","TA"]'::jsonb,
    '[
      {"code":"MATH","nameEn":"Mathematics","nameSi":"ගණිතය","nameTa":"கணிதம்","isReligion":false,"isPractical":false},
      {"code":"ENG","nameEn":"English Literature & Language","nameSi":"ඉංග්‍රීසි","nameTa":"ஆங்கிலம்","isReligion":false,"isPractical":false},
      {"code":"SIN","nameEn":"Sinhala","nameSi":"සිංහල","nameTa":"சிங்களம்","isReligion":false,"isPractical":false},
      {"code":"TAM","nameEn":"Tamil","nameSi":"දෙමළ","nameTa":"தமிழ்","isReligion":false,"isPractical":false},
      {"code":"SCI","nameEn":"Science","nameSi":"විද්‍යාව","nameTa":"அறிவியல்","isReligion":false,"isPractical":true},
      {"code":"ICT","nameEn":"Computer Science & ICT","nameSi":"තොරතුරු තාක්ෂණය","nameTa":"தகவல் தொழில்நுட்பம்","isReligion":false,"isPractical":true},
      {"code":"PHY","nameEn":"Physics","nameSi":"භෞතික විද්‍යාව","nameTa":"இயற்பியல்","isReligion":false,"isPractical":true},
      {"code":"CHE","nameEn":"Chemistry","nameSi":"රසායන විද්‍යාව","nameTa":"வேதியியல்","isReligion":false,"isPractical":true},
      {"code":"ECON","nameEn":"Economics","nameSi":"ආර්ථික විද්‍යාව","nameTa":"பொருளியல்","isReligion":false,"isPractical":false},
      {"code":"COM","nameEn":"Accounting & Business","nameSi":"ගිණුම්කරණය හා ව්‍යාපාර","nameTa":"கணக்கியலும் வணிகமும்","isReligion":false,"isPractical":false},
      {"code":"BUD","nameEn":"Buddhism","nameSi":"බුද්ධ ධර්මය","nameTa":"பௌத்தம்","isReligion":true,"isPractical":false},
      {"code":"CAT","nameEn":"Catholicism","nameSi":"කතෝලික ධර්මය","nameTa":"கத்தோலிக்கம்","isReligion":true,"isPractical":false},
      {"code":"ISL","nameEn":"Islam","nameSi":"ඉස්ලාම් ධර්මය","nameTa":"இஸ்லாம்","isReligion":true,"isPractical":false}
    ]'::jsonb,
    '[
      {"constraintCode":"SUBJECT_MAX_PER_DAY","isHard":false,"weight":10,"enabled":true},
      {"constraintCode":"HEAVY_SUBJECT_LAST_PERIOD","isHard":false,"weight":5,"enabled":true},
      {"constraintCode":"TEACHER_MINIMIZE_GAPS","isHard":false,"weight":3,"enabled":true},
      {"constraintCode":"TEACHER_BALANCE_LOAD","isHard":false,"weight":2,"enabled":true},
      {"constraintCode":"TEACHER_PREFERRED_SLOT","isHard":false,"weight":4,"enabled":true},
      {"constraintCode":"CLASS_TEACHER_FIRST_PERIOD","isHard":false,"weight":5,"enabled":true},
      {"constraintCode":"AVOID_SAME_SUBJECT_TWICE_DAY","isHard":false,"weight":8,"enabled":true}
    ]'::jsonb
)
ON CONFLICT (code) DO NOTHING;

-- ---------- BACKFILL ACTIVE SUBSCRIPTIONS FOR EXISTING SCHOOLS ----------
INSERT INTO school_subscription (school_id, plan_id, status, starts_at, expires_at, auto_renew)
SELECT
    s.id,
    (SELECT id FROM subscription_plan WHERE code = 'STANDARD' LIMIT 1),
    'ACTIVE'::subscription_status,
    now(),
    now() + INTERVAL '1 year',
    FALSE
FROM school s
WHERE NOT EXISTS (
    SELECT 1 FROM school_subscription ss WHERE ss.school_id = s.id
);
