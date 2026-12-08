-- SAB Electroplaters Employee Directory — Supabase PostgreSQL & Storage Schema
-- Run this script once in your Supabase Dashboard -> SQL Editor.
-- All statements are idempotent and will NOT delete or overwrite existing data.

-- 1. Primary employees table (permanent source of truth)
CREATE TABLE IF NOT EXISTS public.employees (
    employee_id TEXT PRIMARY KEY,
    full_name TEXT NOT NULL,
    designation TEXT NOT NULL DEFAULT 'Staff',
    department TEXT NOT NULL DEFAULT 'Electroplating',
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

-- 4. Enable Row Level Security and grant access for the app client
ALTER TABLE public.employees ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.employee_photos ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.status_history ENABLE ROW LEVEL SECURITY;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = 'employees' AND policyname = 'sab_employees_anon_all'
    ) THEN
        CREATE POLICY sab_employees_anon_all ON public.employees
            FOR ALL TO anon, authenticated
            USING (true)
            WITH CHECK (true);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = 'employee_photos' AND policyname = 'sab_employee_photos_anon_all'
    ) THEN
        CREATE POLICY sab_employee_photos_anon_all ON public.employee_photos
            FOR ALL TO anon, authenticated
            USING (true)
            WITH CHECK (true);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_policies WHERE schemaname = 'public' AND tablename = 'status_history' AND policyname = 'sab_status_history_anon_all'
    ) THEN
        CREATE POLICY sab_status_history_anon_all ON public.status_history
            FOR ALL TO anon, authenticated
            USING (true)
            WITH CHECK (true);
    END IF;
END
$$;

-- 5. Ensure Storage bucket "employee-photos" exists and allows directory listing & read/write
INSERT INTO storage.buckets (id, name, public)
VALUES ('employee-photos', 'employee-photos', true)
ON CONFLICT (id) DO UPDATE SET public = true;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_policies WHERE schemaname = 'storage' AND tablename = 'objects' AND policyname = 'sab_employee_photos_storage_read'
    ) THEN
        CREATE POLICY sab_employee_photos_storage_read ON storage.objects
            FOR SELECT TO anon, authenticated
            USING (bucket_id = 'employee-photos');
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_policies WHERE schemaname = 'storage' AND tablename = 'objects' AND policyname = 'sab_employee_photos_storage_insert'
    ) THEN
        CREATE POLICY sab_employee_photos_storage_insert ON storage.objects
            FOR INSERT TO anon, authenticated
            WITH CHECK (bucket_id = 'employee-photos');
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_policies WHERE schemaname = 'storage' AND tablename = 'objects' AND policyname = 'sab_employee_photos_storage_update'
    ) THEN
        CREATE POLICY sab_employee_photos_storage_update ON storage.objects
            FOR UPDATE TO anon, authenticated
            USING (bucket_id = 'employee-photos')
            WITH CHECK (bucket_id = 'employee-photos');
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_policies WHERE schemaname = 'storage' AND tablename = 'objects' AND policyname = 'sab_employee_photos_storage_delete'
    ) THEN
        CREATE POLICY sab_employee_photos_storage_delete ON storage.objects
            FOR DELETE TO anon, authenticated
            USING (bucket_id = 'employee-photos');
    END IF;
END
$$;
