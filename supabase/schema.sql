-- Electroplating SAB Employee Directory — Supabase PostgreSQL & Storage Schema
-- Run this script once in your Supabase Dashboard -> SQL Editor.
-- All statements are idempotent and will NOT delete or overwrite existing data.
-- Security model:
--   * Everyone (anon + authenticated) has SELECT-only access to employees, photos, and status history.
--   * Only the verified Owner account in public.app_owners can INSERT, UPDATE, or DELETE records or upload/delete photos.

-- 1. Primary employees table (permanent source of truth)
CREATE TABLE IF NOT EXISTS public.employees (
    employee_id TEXT PRIMARY KEY,
    full_name TEXT NOT NULL,
    designation TEXT NOT NULL DEFAULT 'Staff',
    department TEXT NOT NULL DEFAULT 'Electroplating',
    team_name TEXT NOT NULL DEFAULT '',
    reporting_person_name TEXT NOT NULL DEFAULT '',
    custom_fields_json TEXT NOT NULL DEFAULT '{}',
    contact_number TEXT NOT NULL DEFAULT '',
    joining_date TEXT NOT NULL DEFAULT '',
    remarks TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'RESIGNED', 'TERMINATED')),
    leaving_date TEXT,
    departure_remarks TEXT,
    needs_verification BOOLEAN NOT NULL DEFAULT FALSE,
    photo_url TEXT,
    photo_storage_path TEXT,
    photo_hash TEXT,
    photo_updated_at BIGINT NOT NULL DEFAULT 0,
    created_at BIGINT NOT NULL DEFAULT 0,
    updated_at BIGINT NOT NULL DEFAULT 0
);

-- Ensure columns exist if an older table was created manually
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS designation TEXT NOT NULL DEFAULT 'Staff';
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS department TEXT NOT NULL DEFAULT 'Electroplating';
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS team_name TEXT NOT NULL DEFAULT '';
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS reporting_person_name TEXT NOT NULL DEFAULT '';
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS custom_fields_json TEXT NOT NULL DEFAULT '{}';
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS contact_number TEXT NOT NULL DEFAULT '';
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS joining_date TEXT NOT NULL DEFAULT '';
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS remarks TEXT NOT NULL DEFAULT '';
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS leaving_date TEXT;
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS departure_remarks TEXT;
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS needs_verification BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS photo_url TEXT;
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS photo_storage_path TEXT;
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS photo_hash TEXT;
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS photo_updated_at BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS created_at BIGINT NOT NULL DEFAULT 0;
ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS updated_at BIGINT NOT NULL DEFAULT 0;

-- 2. Employee photos reference table (supports fast photo sync & deduplication)
CREATE TABLE IF NOT EXISTS public.employee_photos (
    employee_id TEXT PRIMARY KEY,
    photo_url TEXT NOT NULL DEFAULT '',
    storage_path TEXT NOT NULL DEFAULT '',
    photo_hash TEXT NOT NULL DEFAULT '',
    updated_at BIGINT NOT NULL DEFAULT 0
);

-- 3. Employment status change history table
CREATE TABLE IF NOT EXISTS public.status_history (
    id BIGSERIAL PRIMARY KEY,
    employee_id TEXT NOT NULL,
    previous_status TEXT,
    new_status TEXT NOT NULL CHECK (new_status IN ('ACTIVE', 'RESIGNED', 'TERMINATED')),
    effective_date TEXT NOT NULL DEFAULT '',
    remarks TEXT NOT NULL DEFAULT '',
    changed_at BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT status_history_unique_event UNIQUE (employee_id, changed_at, new_status)
);

CREATE INDEX IF NOT EXISTS idx_status_history_employee_id
    ON public.status_history (employee_id);

-- 4. Authorized owner registry (single-owner gate for all writes)
CREATE TABLE IF NOT EXISTS public.app_owners (
    user_id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    email TEXT NOT NULL DEFAULT '',
    created_at BIGINT NOT NULL DEFAULT 0
);

ALTER TABLE public.app_owners ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS sab_app_owners_self_select ON public.app_owners;
CREATE POLICY sab_app_owners_self_select ON public.app_owners
    FOR SELECT TO authenticated
    USING ((SELECT auth.uid()) = user_id);

-- If an owner account already exists in Supabase Auth and app_owners is empty, register it automatically
INSERT INTO public.app_owners (user_id, email, created_at)
SELECT id, COALESCE(email, ''), (EXTRACT(EPOCH FROM now()) * 1000)::BIGINT
FROM auth.users
WHERE NOT EXISTS (SELECT 1 FROM public.app_owners)
ORDER BY created_at ASC
LIMIT 1
ON CONFLICT (user_id) DO NOTHING;

-- Keep the SECURITY DEFINER owner predicate outside exposed public RPC schema.
CREATE SCHEMA IF NOT EXISTS private;
REVOKE ALL ON SCHEMA private FROM PUBLIC, anon;
GRANT USAGE ON SCHEMA private TO authenticated;

CREATE OR REPLACE FUNCTION private.is_directory_owner()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $
    SELECT auth.uid() IS NOT NULL
       AND EXISTS (SELECT 1 FROM public.app_owners WHERE user_id = auth.uid());
$;
REVOKE ALL ON FUNCTION private.is_directory_owner() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.is_directory_owner() TO authenticated;

CREATE OR REPLACE FUNCTION private.claim_first_owner_impl()
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
    uid UUID := auth.uid();
    uemail TEXT := COALESCE(auth.jwt() ->> 'email', '');
    owner_count INT;
BEGIN
    IF uid IS NULL THEN
        RETURN FALSE;
    END IF;

    IF EXISTS (SELECT 1 FROM public.app_owners WHERE user_id = uid) THEN
        RETURN TRUE;
    END IF;

    PERFORM pg_catalog.pg_advisory_xact_lock(78421903);
    SELECT count(*) INTO owner_count FROM public.app_owners;

    IF owner_count = 0 THEN
        INSERT INTO public.app_owners (user_id, email, created_at)
        VALUES (uid, uemail, (EXTRACT(EPOCH FROM pg_catalog.now()) * 1000)::BIGINT)
        ON CONFLICT (user_id) DO NOTHING;
        RETURN TRUE;
    END IF;

    RETURN EXISTS (SELECT 1 FROM public.app_owners WHERE user_id = uid);
END;
$$;

REVOKE ALL ON FUNCTION private.claim_first_owner_impl() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.claim_first_owner_impl() TO authenticated;

-- Keep the PostgREST RPC in public as an invoker-only wrapper.
-- Privileged bootstrap logic lives in the non-exposed private schema.
CREATE OR REPLACE FUNCTION public.claim_first_owner()
RETURNS BOOLEAN
LANGUAGE sql
SECURITY INVOKER
SET search_path = ''
AS $$
    SELECT private.claim_first_owner_impl();
$$;

REVOKE ALL ON FUNCTION public.claim_first_owner() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.claim_first_owner() TO authenticated;

REVOKE ALL ON FUNCTION public.claim_first_owner() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.claim_first_owner() TO authenticated;

-- 5. Least-privilege grants: anon = SELECT ONLY; authenticated = writes gated by owner RLS
GRANT USAGE ON SCHEMA public TO anon, authenticated;

REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE public.employees FROM anon;
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE public.employee_photos FROM anon;
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE public.status_history FROM anon;
REVOKE ALL ON TABLE public.app_owners FROM anon;

-- TRUNCATE bypasses Row Level Security, so explicitly deny it to all client roles.
REVOKE TRUNCATE ON TABLE
    public.employees,
    public.employee_photos,
    public.status_history,
    public.section_profiles,
    public.app_owners
FROM anon, authenticated;

GRANT SELECT ON TABLE public.employees TO anon;
GRANT SELECT ON TABLE public.employee_photos TO anon;
GRANT SELECT ON TABLE public.status_history TO anon;

GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.employees TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.employee_photos TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.status_history TO authenticated;
GRANT SELECT ON TABLE public.app_owners TO authenticated;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO authenticated;

-- 6. Strict Row Level Security policies on PostgreSQL tables
ALTER TABLE public.employees ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.employee_photos ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.status_history ENABLE ROW LEVEL SECURITY;

-- Remove any legacy permissive anonymous-write policies
DROP POLICY IF EXISTS sab_employees_anon_all ON public.employees;
DROP POLICY IF EXISTS sab_employee_photos_anon_all ON public.employee_photos;
DROP POLICY IF EXISTS sab_status_history_anon_all ON public.status_history;

-- Employees: public SELECT, owner-only INSERT/UPDATE/DELETE
DROP POLICY IF EXISTS sab_employees_public_read ON public.employees;
CREATE POLICY sab_employees_public_read ON public.employees
    FOR SELECT TO anon, authenticated
    USING (true);

DROP POLICY IF EXISTS sab_employees_owner_insert ON public.employees;
CREATE POLICY sab_employees_owner_insert ON public.employees
    FOR INSERT TO authenticated
    WITH CHECK (private.is_directory_owner());

DROP POLICY IF EXISTS sab_employees_owner_update ON public.employees;
CREATE POLICY sab_employees_owner_update ON public.employees
    FOR UPDATE TO authenticated
    USING (private.is_directory_owner())
    WITH CHECK (private.is_directory_owner());

DROP POLICY IF EXISTS sab_employees_owner_delete ON public.employees;
CREATE POLICY sab_employees_owner_delete ON public.employees
    FOR DELETE TO authenticated
    USING (private.is_directory_owner());

-- Employee photos table: public SELECT, owner-only INSERT/UPDATE/DELETE
DROP POLICY IF EXISTS sab_employee_photos_public_read ON public.employee_photos;
CREATE POLICY sab_employee_photos_public_read ON public.employee_photos
    FOR SELECT TO anon, authenticated
    USING (true);

DROP POLICY IF EXISTS sab_employee_photos_owner_insert ON public.employee_photos;
CREATE POLICY sab_employee_photos_owner_insert ON public.employee_photos
    FOR INSERT TO authenticated
    WITH CHECK (private.is_directory_owner());

DROP POLICY IF EXISTS sab_employee_photos_owner_update ON public.employee_photos;
CREATE POLICY sab_employee_photos_owner_update ON public.employee_photos
    FOR UPDATE TO authenticated
    USING (private.is_directory_owner())
    WITH CHECK (private.is_directory_owner());

DROP POLICY IF EXISTS sab_employee_photos_owner_delete ON public.employee_photos;
CREATE POLICY sab_employee_photos_owner_delete ON public.employee_photos
    FOR DELETE TO authenticated
    USING (private.is_directory_owner());

-- Status history table: public SELECT, owner-only INSERT/UPDATE/DELETE
DROP POLICY IF EXISTS sab_status_history_public_read ON public.status_history;
CREATE POLICY sab_status_history_public_read ON public.status_history
    FOR SELECT TO anon, authenticated
    USING (true);

DROP POLICY IF EXISTS sab_status_history_owner_insert ON public.status_history;
CREATE POLICY sab_status_history_owner_insert ON public.status_history
    FOR INSERT TO authenticated
    WITH CHECK (private.is_directory_owner());

DROP POLICY IF EXISTS sab_status_history_owner_update ON public.status_history;
CREATE POLICY sab_status_history_owner_update ON public.status_history
    FOR UPDATE TO authenticated
    USING (private.is_directory_owner())
    WITH CHECK (private.is_directory_owner());

DROP POLICY IF EXISTS sab_status_history_owner_delete ON public.status_history;
CREATE POLICY sab_status_history_owner_delete ON public.status_history
    FOR DELETE TO authenticated
    USING (private.is_directory_owner());

-- 3b. Section Management fixed leadership profiles (Chinese Boss 01, Chinese Boss 02, Supervisor)
CREATE TABLE IF NOT EXISTS public.section_profiles (
    slot_key TEXT PRIMARY KEY,
    slot_title TEXT NOT NULL,
    display_order INT NOT NULL DEFAULT 1,
    full_name TEXT NOT NULL DEFAULT '',
    designation TEXT NOT NULL DEFAULT '',
    department TEXT NOT NULL DEFAULT '',
    contact_info TEXT NOT NULL DEFAULT '',
    remarks TEXT NOT NULL DEFAULT '',
    photo_url TEXT,
    photo_storage_path TEXT,
    photo_hash TEXT,
    photo_updated_at BIGINT NOT NULL DEFAULT 0,
    updated_at BIGINT NOT NULL DEFAULT 0
);

ALTER TABLE public.section_profiles ENABLE ROW LEVEL SECURITY;

REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE public.section_profiles FROM anon;
GRANT SELECT ON TABLE public.section_profiles TO anon;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.section_profiles TO authenticated;

DROP POLICY IF EXISTS sab_section_profiles_public_read ON public.section_profiles;
CREATE POLICY sab_section_profiles_public_read ON public.section_profiles
    FOR SELECT TO anon, authenticated
    USING (true);

DROP POLICY IF EXISTS sab_section_profiles_owner_insert ON public.section_profiles;
CREATE POLICY sab_section_profiles_owner_insert ON public.section_profiles
    FOR INSERT TO authenticated
    WITH CHECK (private.is_directory_owner());

DROP POLICY IF EXISTS sab_section_profiles_owner_update ON public.section_profiles;
CREATE POLICY sab_section_profiles_owner_update ON public.section_profiles
    FOR UPDATE TO authenticated
    USING (private.is_directory_owner())
    WITH CHECK (private.is_directory_owner());

DROP POLICY IF EXISTS sab_section_profiles_owner_delete ON public.section_profiles;
CREATE POLICY sab_section_profiles_owner_delete ON public.section_profiles
    FOR DELETE TO authenticated
    USING (private.is_directory_owner());

-- 7. Canonical Storage bucket "employee-photos": public SELECT, owner-only INSERT/UPDATE/DELETE
INSERT INTO storage.buckets (id, name, public)
VALUES ('employee-photos', 'employee-photos', true)
ON CONFLICT (id) DO UPDATE SET public = true;

DROP POLICY IF EXISTS sab_employee_photos_bucket_read ON storage.buckets;
CREATE POLICY sab_employee_photos_bucket_read ON storage.buckets
    FOR SELECT TO anon, authenticated
    USING (id = 'employee-photos');

DROP POLICY IF EXISTS sab_employee_photos_storage_read ON storage.objects;
CREATE POLICY sab_employee_photos_storage_read ON storage.objects
    FOR SELECT TO anon, authenticated
    USING (bucket_id = 'employee-photos');

DROP POLICY IF EXISTS sab_employee_photos_storage_insert ON storage.objects;
CREATE POLICY sab_employee_photos_storage_insert ON storage.objects
    FOR INSERT TO authenticated
    WITH CHECK (bucket_id = 'employee-photos' AND private.is_directory_owner());

DROP POLICY IF EXISTS sab_employee_photos_storage_update ON storage.objects;
CREATE POLICY sab_employee_photos_storage_update ON storage.objects
    FOR UPDATE TO authenticated
    USING (bucket_id = 'employee-photos' AND private.is_directory_owner())
    WITH CHECK (bucket_id = 'employee-photos' AND private.is_directory_owner());

DROP POLICY IF EXISTS sab_employee_photos_storage_delete ON storage.objects;
CREATE POLICY sab_employee_photos_storage_delete ON storage.objects
    FOR DELETE TO authenticated
    USING (bucket_id = 'employee-photos' AND private.is_directory_owner());

-- 8. Enable Supabase Realtime live updates across devices (safe & idempotent)
ALTER TABLE public.employees REPLICA IDENTITY FULL;
ALTER TABLE public.employee_photos REPLICA IDENTITY FULL;
ALTER TABLE public.status_history REPLICA IDENTITY FULL;
ALTER TABLE public.section_profiles REPLICA IDENTITY FULL;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_publication WHERE pubname = 'supabase_realtime') THEN
        BEGIN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.employees;
        EXCEPTION WHEN duplicate_object THEN NULL;
        END;
        BEGIN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.employee_photos;
        EXCEPTION WHEN duplicate_object THEN NULL;
        END;
        BEGIN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.status_history;
        EXCEPTION WHEN duplicate_object THEN NULL;
        END;
        BEGIN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.section_profiles;
        EXCEPTION WHEN duplicate_object THEN NULL;
        END;
    END IF;
END $$;

-- 9. Reload PostgREST schema cache immediately
NOTIFY pgrst, 'reload schema';
