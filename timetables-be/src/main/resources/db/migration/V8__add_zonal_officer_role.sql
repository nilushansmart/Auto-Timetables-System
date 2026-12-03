-- =====================================================================
-- V8: Add ZONAL_OFFICER to user_role enum (must commit before referencing)
-- =====================================================================
ALTER TYPE user_role ADD VALUE IF NOT EXISTS 'ZONAL_OFFICER';
