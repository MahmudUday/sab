package com.example.data.remote

import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.SectionProfileEntity
import com.example.data.model.SectionSlot
import com.example.data.model.StatusHistoryEntity
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SupabaseEmployeeRecord(
    val employeeId: String,
    val fullName: String,
    val designation: String,
    val department: String = "Electroplating",
    val teamName: String = "",
    val reportingPersonName: String = "",
    val contactNumber: String = "",
    val joiningDate: String = "",
    val remarks: String = "",
    val status: EmploymentStatus = EmploymentStatus.ACTIVE,
    val leavingDate: String? = null,
    val departureRemarks: String? = null,
    val needsVerification: Boolean = false,
    val photoUrl: String? = null,
    val photoStoragePath: String? = null,
    val photoHash: String? = null,
    val photoUpdatedAt: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val customFieldsJson: String = "{}"
) {
    fun toEntity(
        existingLocal: EmployeeEntity? = null,
        localPhotoPathToKeep: String? = null
    ): EmployeeEntity {
        val hasLocalFile = !localPhotoPathToKeep.isNullOrBlank()
        val hasCloudUrl = !photoUrl.isNullOrBlank()
        val resolvedSyncStatus = when {
            hasLocalFile && hasCloudUrl -> PhotoSyncStatus.SYNCED
            hasCloudUrl -> PhotoSyncStatus.SYNCED
            existingLocal != null -> existingLocal.photoSyncStatus
            else -> PhotoSyncStatus.NONE
        }
        return EmployeeEntity(
            employeeId = employeeId,
            fullName = fullName,
            designation = designation,
            department = department,
            teamName = teamName,
            reportingPersonName = reportingPersonName,
            customFieldsJson = customFieldsJson,
            photoPath = localPhotoPathToKeep,
            joiningDate = joiningDate,
            contactNumber = contactNumber,
            remarks = remarks,
            status = status,
            leavingDate = leavingDate,
            departureRemarks = departureRemarks,
            needsVerification = needsVerification,
            createdAt = if (createdAt > 0L) createdAt else (existingLocal?.createdAt ?: System.currentTimeMillis()),
            updatedAt = if (updatedAt > 0L) updatedAt else (existingLocal?.updatedAt ?: System.currentTimeMillis()),
            photoHash = photoHash ?: existingLocal?.photoHash,
            remotePhotoUrl = photoUrl ?: existingLocal?.remotePhotoUrl,
            photoSyncStatus = resolvedSyncStatus,
            photoUpdatedAt = if (photoUpdatedAt > 0L) photoUpdatedAt else (existingLocal?.photoUpdatedAt ?: 0L)
        )
    }

    companion object {
        fun fromEntity(entity: EmployeeEntity): SupabaseEmployeeRecord {
            val resolvedStoragePath = when {
                !entity.photoHash.isNullOrBlank() ->
                    SupabaseConfig.buildObjectPath(entity.employeeId, entity.photoHash)
                else -> null
            }
            return SupabaseEmployeeRecord(
                employeeId = entity.employeeId.trim(),
                fullName = entity.fullName.trim(),
                designation = entity.designation.trim(),
                department = entity.department.trim().ifBlank { "Electroplating" },
                teamName = entity.teamName.trim(),
                reportingPersonName = entity.reportingPersonName.trim(),
                customFieldsJson = entity.customFieldsJson,
                contactNumber = entity.contactNumber.trim(),
                joiningDate = entity.joiningDate.trim(),
                remarks = entity.remarks.trim(),
                status = entity.status,
                leavingDate = entity.leavingDate?.trim()?.takeIf { it.isNotBlank() },
                departureRemarks = entity.departureRemarks?.trim()?.takeIf { it.isNotBlank() },
                needsVerification = entity.needsVerification,
                photoUrl = entity.remotePhotoUrl?.trim()?.takeIf { it.isNotBlank() },
                photoStoragePath = resolvedStoragePath,
                photoHash = entity.photoHash?.trim()?.takeIf { it.isNotBlank() },
                photoUpdatedAt = entity.photoUpdatedAt,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt
            )
        }
    }
}

data class SupabaseHistoryRecord(
    val employeeId: String,
    val previousStatus: EmploymentStatus? = null,
    val newStatus: EmploymentStatus,
    val effectiveDate: String = "",
    val remarks: String = "",
    val changedAt: Long = 0L
) {
    fun toEntity(): StatusHistoryEntity = StatusHistoryEntity(
        employeeId = employeeId,
        previousStatus = previousStatus,
        newStatus = newStatus,
        effectiveDate = effectiveDate,
        remarks = remarks,
        changedAt = changedAt
    )

    companion object {
        fun fromEntity(entity: StatusHistoryEntity): SupabaseHistoryRecord = SupabaseHistoryRecord(
            employeeId = entity.employeeId.trim(),
            previousStatus = entity.previousStatus,
            newStatus = entity.newStatus,
            effectiveDate = entity.effectiveDate.trim(),
            remarks = entity.remarks.trim(),
            changedAt = entity.changedAt
        )
    }
}

data class SupabaseTableProbe(
    val tableName: String,
    val exists: Boolean,
    val rowCountSampled: Int = 0,
    val httpCode: Int = 0,
    val errorCode: String = "",
    val errorMessage: String = ""
) {
    val isAuthOrPermissionError: Boolean
        get() = httpCode == 401 || httpCode == 403 || errorCode.equals("42501", ignoreCase = true)
}

data class SupabaseDatabaseHealth(
    val isConfigured: Boolean,
    val baseUrl: String,
    val targetBucket: String,
    val configuredBucketRaw: String,
    val bucketMismatchDetected: Boolean,
    val employeesTable: SupabaseTableProbe,
    val employeePhotosTable: SupabaseTableProbe,
    val statusHistoryTable: SupabaseTableProbe,
    val storageObjectsFound: Int,
    val storageAccessible: Boolean = true,
    val storageError: String? = null
) {
    val missingTables: List<String>
        get() = buildList {
            if (!employeesTable.exists && !employeesTable.isAuthOrPermissionError) add("public.employees")
            if (!employeePhotosTable.exists && !employeePhotosTable.isAuthOrPermissionError) add("public.employee_photos")
            if (!statusHistoryTable.exists && !statusHistoryTable.isAuthOrPermissionError) add("public.status_history")
        }

    val permissionErrorMessage: String?
        get() {
            val blocked = listOf(employeesTable, employeePhotosTable, statusHistoryTable)
                .firstOrNull { it.isAuthOrPermissionError }
                ?: return null
            return "HTTP ${blocked.httpCode} on ${blocked.tableName}: ${blocked.errorMessage.ifBlank { "Check SUPABASE_ANON_KEY and RLS policies/GRANTs" }}"
        }

    val isSchemaHealthy: Boolean
        get() = employeesTable.exists && employeePhotosTable.exists && statusHistoryTable.exists
}

data class SupabaseSectionProfileRecord(
    val slotKey: String,
    val slotTitle: String,
    val displayOrder: Int,
    val fullName: String = "",
    val designation: String = "",
    val department: String = "",
    val contactInfo: String = "",
    val remarks: String = "",
    val photoUrl: String? = null,
    val photoStoragePath: String? = null,
    val photoHash: String? = null,
    val photoUpdatedAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun toEntity(
        existingLocal: SectionProfileEntity? = null,
        localPhotoPathToKeep: String? = null
    ): SectionProfileEntity {
        val canonicalSlot = SectionSlot.fromKey(slotKey)
        val hasCloudUrl = !photoUrl.isNullOrBlank()
        val syncStatus = when {
            hasCloudUrl -> PhotoSyncStatus.SYNCED
            existingLocal != null -> existingLocal.photoSyncStatus
            else -> PhotoSyncStatus.NONE
        }
        return SectionProfileEntity(
            slotKey = canonicalSlot?.slotKey ?: slotKey.trim(),
            slotTitle = canonicalSlot?.slotTitle ?: slotTitle.ifBlank { slotKey },
            displayOrder = canonicalSlot?.displayOrder ?: displayOrder,
            fullName = fullName,
            designation = designation,
            department = department,
            contactInfo = contactInfo,
            remarks = remarks,
            photoPath = localPhotoPathToKeep,
            photoHash = photoHash ?: existingLocal?.photoHash,
            remotePhotoUrl = photoUrl ?: existingLocal?.remotePhotoUrl,
            photoSyncStatus = syncStatus,
            photoUpdatedAt = if (photoUpdatedAt > 0L) photoUpdatedAt else (existingLocal?.photoUpdatedAt ?: 0L),
            updatedAt = updatedAt,
            pendingSync = false
        )
    }

    companion object {
        fun fromEntity(entity: SectionProfileEntity): SupabaseSectionProfileRecord {
            val resolvedStoragePath = entity.photoHash?.takeIf { it.isNotBlank() }?.let {
                SupabaseConfig.buildSectionObjectPath(entity.slotKey, it)
            }
            return SupabaseSectionProfileRecord(
                slotKey = entity.slotKey.trim(),
                slotTitle = entity.slotTitle.trim(),
                displayOrder = entity.displayOrder,
                fullName = entity.fullName.trim(),
                designation = entity.designation.trim(),
                department = entity.department.trim(),
                contactInfo = entity.contactInfo.trim(),
                remarks = entity.remarks.trim(),
                photoUrl = entity.remotePhotoUrl?.trim()?.takeIf { it.isNotBlank() },
                photoStoragePath = resolvedStoragePath,
                photoHash = entity.photoHash?.trim()?.takeIf { it.isNotBlank() },
                photoUpdatedAt = entity.photoUpdatedAt,
                updatedAt = entity.updatedAt
            )
        }
    }
}

interface SupabaseEmployeeTransport {
    fun isConfigured(): Boolean
    fun inspectDatabaseHealth(): Result<SupabaseDatabaseHealth>
    fun fetchAllEmployees(): Result<List<SupabaseEmployeeRecord>>
    fun upsertEmployees(records: List<SupabaseEmployeeRecord>): Result<Unit>
    fun deleteEmployee(employeeId: String): Result<Unit>
    fun fetchAllStatusHistory(): Result<List<SupabaseHistoryRecord>>
    fun upsertStatusHistory(records: List<SupabaseHistoryRecord>): Result<Unit>
    fun upsertPhotoReferencesBatch(records: List<RemotePhotoRecord>): Result<Unit>
    fun listBucketPhotos(): Result<List<RemotePhotoRecord>>
    fun fetchSectionProfiles(): Result<List<SupabaseSectionProfileRecord>> = Result.success(emptyList())
    fun upsertSectionProfiles(records: List<SupabaseSectionProfileRecord>): Result<Unit> = Result.success(Unit)
}

object SupabaseSchemaSql {
    val SCRIPT: String = """
        -- Electroplating SAB Employee Directory — Supabase PostgreSQL & Storage Schema
        -- Run once in Supabase Dashboard -> SQL Editor (idempotent; preserves existing data).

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

        CREATE TABLE IF NOT EXISTS public.employee_photos (
            employee_id TEXT PRIMARY KEY,
            photo_url TEXT NOT NULL DEFAULT '',
            storage_path TEXT NOT NULL DEFAULT '',
            photo_hash TEXT NOT NULL DEFAULT '',
            updated_at BIGINT NOT NULL DEFAULT 0
        );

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

        CREATE TABLE IF NOT EXISTS public.app_owners (
            user_id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
            email TEXT NOT NULL DEFAULT '',
            created_at BIGINT NOT NULL DEFAULT 0
        );

        ALTER TABLE public.app_owners ENABLE ROW LEVEL SECURITY;

        DROP POLICY IF EXISTS sab_app_owners_self_select ON public.app_owners;
        CREATE POLICY sab_app_owners_self_select ON public.app_owners
            FOR SELECT TO authenticated
            USING (auth.uid() = user_id);

        INSERT INTO public.app_owners (user_id, email, created_at)
        SELECT id, COALESCE(email, ''), (EXTRACT(EPOCH FROM now()) * 1000)::BIGINT
        FROM auth.users
        WHERE NOT EXISTS (SELECT 1 FROM public.app_owners)
        ORDER BY created_at ASC
        LIMIT 1
        ON CONFLICT (user_id) DO NOTHING;

        CREATE OR REPLACE FUNCTION public.is_directory_owner()
        RETURNS BOOLEAN
        LANGUAGE sql
        STABLE
        SECURITY DEFINER
        SET search_path = public
        AS $$
            SELECT auth.uid() IS NOT NULL
               AND EXISTS (SELECT 1 FROM public.app_owners WHERE user_id = auth.uid());
        $$;

        CREATE OR REPLACE FUNCTION public.claim_first_owner()
        RETURNS BOOLEAN
        LANGUAGE plpgsql
        SECURITY DEFINER
        SET search_path = public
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

            PERFORM pg_advisory_xact_lock(78421903);
            SELECT count(*) INTO owner_count FROM public.app_owners;
            IF owner_count = 0 THEN
                INSERT INTO public.app_owners (user_id, email, created_at)
                VALUES (uid, uemail, (EXTRACT(EPOCH FROM now()) * 1000)::BIGINT)
                ON CONFLICT (user_id) DO NOTHING;
                RETURN TRUE;
            END IF;

            RETURN EXISTS (SELECT 1 FROM public.app_owners WHERE user_id = uid);
        END;
        $$;

        REVOKE ALL ON FUNCTION public.is_directory_owner() FROM PUBLIC;
        GRANT EXECUTE ON FUNCTION public.is_directory_owner() TO anon, authenticated;

        REVOKE ALL ON FUNCTION public.claim_first_owner() FROM PUBLIC;
        GRANT EXECUTE ON FUNCTION public.claim_first_owner() TO authenticated;

        GRANT USAGE ON SCHEMA public TO anon, authenticated;

        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE public.employees FROM anon;
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE public.employee_photos FROM anon;
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE public.status_history FROM anon;
        REVOKE ALL ON TABLE public.app_owners FROM anon;

        GRANT SELECT ON TABLE public.employees TO anon;
        GRANT SELECT ON TABLE public.employee_photos TO anon;
        GRANT SELECT ON TABLE public.status_history TO anon;

        GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.employees TO authenticated;
        GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.employee_photos TO authenticated;
        GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.status_history TO authenticated;
        GRANT SELECT ON TABLE public.app_owners TO authenticated;
        GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO authenticated;

        ALTER TABLE public.employees ENABLE ROW LEVEL SECURITY;
        ALTER TABLE public.employee_photos ENABLE ROW LEVEL SECURITY;
        ALTER TABLE public.status_history ENABLE ROW LEVEL SECURITY;

        DROP POLICY IF EXISTS sab_employees_anon_all ON public.employees;
        DROP POLICY IF EXISTS sab_employee_photos_anon_all ON public.employee_photos;
        DROP POLICY IF EXISTS sab_status_history_anon_all ON public.status_history;

        DROP POLICY IF EXISTS sab_employees_public_read ON public.employees;
        CREATE POLICY sab_employees_public_read ON public.employees
            FOR SELECT TO anon, authenticated USING (true);
        DROP POLICY IF EXISTS sab_employees_owner_insert ON public.employees;
        CREATE POLICY sab_employees_owner_insert ON public.employees
            FOR INSERT TO authenticated WITH CHECK (public.is_directory_owner());
        DROP POLICY IF EXISTS sab_employees_owner_update ON public.employees;
        CREATE POLICY sab_employees_owner_update ON public.employees
            FOR UPDATE TO authenticated USING (public.is_directory_owner()) WITH CHECK (public.is_directory_owner());
        DROP POLICY IF EXISTS sab_employees_owner_delete ON public.employees;
        CREATE POLICY sab_employees_owner_delete ON public.employees
            FOR DELETE TO authenticated USING (public.is_directory_owner());

        DROP POLICY IF EXISTS sab_employee_photos_public_read ON public.employee_photos;
        CREATE POLICY sab_employee_photos_public_read ON public.employee_photos
            FOR SELECT TO anon, authenticated USING (true);
        DROP POLICY IF EXISTS sab_employee_photos_owner_insert ON public.employee_photos;
        CREATE POLICY sab_employee_photos_owner_insert ON public.employee_photos
            FOR INSERT TO authenticated WITH CHECK (public.is_directory_owner());
        DROP POLICY IF EXISTS sab_employee_photos_owner_update ON public.employee_photos;
        CREATE POLICY sab_employee_photos_owner_update ON public.employee_photos
            FOR UPDATE TO authenticated USING (public.is_directory_owner()) WITH CHECK (public.is_directory_owner());
        DROP POLICY IF EXISTS sab_employee_photos_owner_delete ON public.employee_photos;
        CREATE POLICY sab_employee_photos_owner_delete ON public.employee_photos
            FOR DELETE TO authenticated USING (public.is_directory_owner());

        DROP POLICY IF EXISTS sab_status_history_public_read ON public.status_history;
        CREATE POLICY sab_status_history_public_read ON public.status_history
            FOR SELECT TO anon, authenticated USING (true);
        DROP POLICY IF EXISTS sab_status_history_owner_insert ON public.status_history;
        CREATE POLICY sab_status_history_owner_insert ON public.status_history
            FOR INSERT TO authenticated WITH CHECK (public.is_directory_owner());
        DROP POLICY IF EXISTS sab_status_history_owner_update ON public.status_history;
        CREATE POLICY sab_status_history_owner_update ON public.status_history
            FOR UPDATE TO authenticated USING (public.is_directory_owner()) WITH CHECK (public.is_directory_owner());
        DROP POLICY IF EXISTS sab_status_history_owner_delete ON public.status_history;
        CREATE POLICY sab_status_history_owner_delete ON public.status_history
            FOR DELETE TO authenticated USING (public.is_directory_owner());

        INSERT INTO storage.buckets (id, name, public)
        VALUES ('employee-photos', 'employee-photos', true)
        ON CONFLICT (id) DO UPDATE SET public = true;

        DROP POLICY IF EXISTS sab_employee_photos_bucket_read ON storage.buckets;
        CREATE POLICY sab_employee_photos_bucket_read ON storage.buckets
            FOR SELECT TO anon, authenticated USING (id = 'employee-photos');

        DROP POLICY IF EXISTS sab_employee_photos_storage_read ON storage.objects;
        CREATE POLICY sab_employee_photos_storage_read ON storage.objects
            FOR SELECT TO anon, authenticated USING (bucket_id = 'employee-photos');

        DROP POLICY IF EXISTS sab_employee_photos_storage_insert ON storage.objects;
        CREATE POLICY sab_employee_photos_storage_insert ON storage.objects
            FOR INSERT TO authenticated WITH CHECK (bucket_id = 'employee-photos' AND public.is_directory_owner());

        DROP POLICY IF EXISTS sab_employee_photos_storage_update ON storage.objects;
        CREATE POLICY sab_employee_photos_storage_update ON storage.objects
            FOR UPDATE TO authenticated
            USING (bucket_id = 'employee-photos' AND public.is_directory_owner())
            WITH CHECK (bucket_id = 'employee-photos' AND public.is_directory_owner());

        DROP POLICY IF EXISTS sab_employee_photos_storage_delete ON storage.objects;
        CREATE POLICY sab_employee_photos_storage_delete ON storage.objects
            FOR DELETE TO authenticated USING (bucket_id = 'employee-photos' AND public.is_directory_owner());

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
            FOR SELECT TO anon, authenticated USING (true);
        DROP POLICY IF EXISTS sab_section_profiles_owner_insert ON public.section_profiles;
        CREATE POLICY sab_section_profiles_owner_insert ON public.section_profiles
            FOR INSERT TO authenticated WITH CHECK (public.is_directory_owner());
        DROP POLICY IF EXISTS sab_section_profiles_owner_update ON public.section_profiles;
        CREATE POLICY sab_section_profiles_owner_update ON public.section_profiles
            FOR UPDATE TO authenticated USING (public.is_directory_owner()) WITH CHECK (public.is_directory_owner());
        DROP POLICY IF EXISTS sab_section_profiles_owner_delete ON public.section_profiles;
        CREATE POLICY sab_section_profiles_owner_delete ON public.section_profiles
            FOR DELETE TO authenticated USING (public.is_directory_owner());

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

        NOTIFY pgrst, 'reload schema';
    """.trimIndent()
}

/**
 * Pure Kotlin JSON serializer/deserializer (no android.jar org.json dependency) so all
 * Supabase PostgREST mapping logic can be thoroughly unit-tested on the JVM.
 */
object SupabaseEmployeeMapper {

    fun toEmployeesUpsertJson(records: List<SupabaseEmployeeRecord>): String {
        if (records.isEmpty()) return "[]"
        return records.joinToString(",", "[", "]") { r ->
            buildString {
                append('{')
                append("\"employee_id\":${q(r.employeeId)},")
                append("\"full_name\":${q(r.fullName)},")
                append("\"designation\":${q(r.designation)},")
                append("\"department\":${q(r.department)},")
                append("\"team_name\":${q(r.teamName)},")
                append("\"reporting_person_name\":${q(r.reportingPersonName)},")
                append("\"custom_fields_json\":${q(r.customFieldsJson)},")
                append("\"custom_fields_json\":${q(r.customFieldsJson)},")
                append("\"contact_number\":${q(r.contactNumber)},")
                append("\"joining_date\":${q(r.joiningDate)},")
                append("\"remarks\":${q(r.remarks)},")
                append("\"status\":${q(r.status.name)},")
                append("\"leaving_date\":${qNullable(r.leavingDate)},")
                append("\"departure_remarks\":${qNullable(r.departureRemarks)},")
                append("\"needs_verification\":${r.needsVerification},")
                append("\"photo_url\":${qNullable(r.photoUrl)},")
                append("\"photo_storage_path\":${qNullable(r.photoStoragePath)},")
                append("\"photo_hash\":${qNullable(r.photoHash)},")
                append("\"photo_updated_at\":${r.photoUpdatedAt},")
                append("\"created_at\":${r.createdAt},")
                append("\"updated_at\":${r.updatedAt}")
                append('}')
            }
        }
    }

    fun parseEmployeesArray(jsonText: String): List<SupabaseEmployeeRecord> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        @Suppress("UNCHECKED_CAST")
        val list = SimpleJsonReader(trimmed).parseValue() as? List<Any?> ?: return emptyList()
        return list.mapNotNull { entry ->
            @Suppress("UNCHECKED_CAST")
            val obj = entry as? Map<String, Any?> ?: return@mapNotNull null
            parseEmployeeMap(obj)
        }
    }

    fun parseEmployeeMap(obj: Map<String, Any?>): SupabaseEmployeeRecord? {
        val id = str(obj, "employee_id").trim()
        val name = str(obj, "full_name").trim()
        if (id.isBlank() || name.isBlank()) return null
        return SupabaseEmployeeRecord(
            employeeId = id,
            fullName = name,
            designation = str(obj, "designation").ifBlank { "Staff" },
            department = str(obj, "department").ifBlank { "Electroplaters" },
            teamName = str(obj, "team_name").trim(),
            reportingPersonName = str(obj, "reporting_person_name").trim(),
            customFieldsJson = str(obj, "custom_fields_json").ifBlank { "{}" },
            customFieldsJson = str(obj, "custom_fields_json").ifBlank { "{}" },
            contactNumber = str(obj, "contact_number").trim(),
            joiningDate = str(obj, "joining_date").trim(),
            remarks = str(obj, "remarks").trim(),
            status = EmploymentStatus.fromString(str(obj, "status").ifBlank { "ACTIVE" }),
            leavingDate = nullableStr(obj, "leaving_date"),
            departureRemarks = nullableStr(obj, "departure_remarks"),
            needsVerification = boolVal(obj, "needs_verification"),
            photoUrl = nullableStr(obj, "photo_url"),
            photoStoragePath = nullableStr(obj, "photo_storage_path"),
            photoHash = nullableStr(obj, "photo_hash"),
            photoUpdatedAt = longVal(obj, "photo_updated_at"),
            createdAt = longVal(obj, "created_at"),
            updatedAt = longVal(obj, "updated_at")
        )
    }

    fun toStatusHistoryUpsertJson(records: List<SupabaseHistoryRecord>): String {
        if (records.isEmpty()) return "[]"
        return records.joinToString(",", "[", "]") { r ->
            buildString {
                append('{')
                append("\"employee_id\":${q(r.employeeId)},")
                append("\"previous_status\":${qNullable(r.previousStatus?.name)},")
                append("\"new_status\":${q(r.newStatus.name)},")
                append("\"effective_date\":${q(r.effectiveDate)},")
                append("\"remarks\":${q(r.remarks)},")
                append("\"changed_at\":${r.changedAt}")
                append('}')
            }
        }
    }

    fun parseStatusHistoryArray(jsonText: String): List<SupabaseHistoryRecord> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        @Suppress("UNCHECKED_CAST")
        val list = SimpleJsonReader(trimmed).parseValue() as? List<Any?> ?: return emptyList()
        return list.mapNotNull { entry ->
            @Suppress("UNCHECKED_CAST")
            val obj = entry as? Map<String, Any?> ?: return@mapNotNull null
            val id = str(obj, "employee_id").trim()
            if (id.isBlank()) return@mapNotNull null
            val prevRaw = nullableStr(obj, "previous_status")
            SupabaseHistoryRecord(
                employeeId = id,
                previousStatus = prevRaw?.let { EmploymentStatus.fromString(it) },
                newStatus = EmploymentStatus.fromString(str(obj, "new_status").ifBlank { "ACTIVE" }),
                effectiveDate = str(obj, "effective_date").trim(),
                remarks = str(obj, "remarks").trim(),
                changedAt = longVal(obj, "changed_at")
            )
        }
    }

    fun toPhotoReferencesUpsertJson(records: List<RemotePhotoRecord>): String {
        if (records.isEmpty()) return "[]"
        return records.joinToString(",", "[", "]") { r ->
            buildString {
                append('{')
                append("\"employee_id\":${q(r.employeeId)},")
                append("\"photo_url\":${q(r.photoUrl)},")
                append("\"storage_path\":${q(r.storagePath)},")
                append("\"photo_hash\":${q(r.photoHash)},")
                append("\"updated_at\":${r.updatedAt}")
                append('}')
            }
        }
    }

    fun toSectionProfilesUpsertJson(records: List<SupabaseSectionProfileRecord>): String {
        if (records.isEmpty()) return "[]"
        return records.joinToString(",", "[", "]") { r ->
            buildString {
                append('{')
                append("\"slot_key\":${q(r.slotKey)},")
                append("\"slot_title\":${q(r.slotTitle)},")
                append("\"display_order\":${r.displayOrder},")
                append("\"full_name\":${q(r.fullName)},")
                append("\"designation\":${q(r.designation)},")
                append("\"department\":${q(r.department)},")
                append("\"contact_info\":${q(r.contactInfo)},")
                append("\"remarks\":${q(r.remarks)},")
                append("\"photo_url\":${qNullable(r.photoUrl)},")
                append("\"photo_storage_path\":${qNullable(r.photoStoragePath)},")
                append("\"photo_hash\":${qNullable(r.photoHash)},")
                append("\"photo_updated_at\":${r.photoUpdatedAt},")
                append("\"updated_at\":${r.updatedAt}")
                append('}')
            }
        }
    }

    fun parseSectionProfilesArray(jsonText: String): List<SupabaseSectionProfileRecord> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        @Suppress("UNCHECKED_CAST")
        val list = SimpleJsonReader(trimmed).parseValue() as? List<Any?> ?: return emptyList()
        return list.mapNotNull { entry ->
            @Suppress("UNCHECKED_CAST")
            val obj = entry as? Map<String, Any?> ?: return@mapNotNull null
            parseSectionProfileMap(obj)
        }
    }

    fun parseSectionProfileMap(obj: Map<String, Any?>): SupabaseSectionProfileRecord? {
        val key = str(obj, "slot_key").trim()
        if (key.isBlank()) return null
        return SupabaseSectionProfileRecord(
            slotKey = key,
            slotTitle = str(obj, "slot_title").ifBlank { SectionSlot.fromKey(key)?.slotTitle ?: key },
            displayOrder = longVal(obj, "display_order").toInt().takeIf { it > 0 }
                ?: SectionSlot.fromKey(key)?.displayOrder
                ?: 99,
            fullName = str(obj, "full_name").trim(),
            designation = str(obj, "designation").trim(),
            department = str(obj, "department").trim(),
            contactInfo = str(obj, "contact_info").trim(),
            remarks = str(obj, "remarks").trim(),
            photoUrl = nullableStr(obj, "photo_url"),
            photoStoragePath = nullableStr(obj, "photo_storage_path"),
            photoHash = nullableStr(obj, "photo_hash"),
            photoUpdatedAt = longVal(obj, "photo_updated_at"),
            updatedAt = longVal(obj, "updated_at")
        )
    }

    fun parsePostgrestError(jsonText: String): Pair<String, String> {
        return runCatching {
            @Suppress("UNCHECKED_CAST")
            val map = SimpleJsonReader(jsonText).parseValue() as? Map<String, Any?> ?: return@runCatching "" to ""
            str(map, "code") to str(map, "message")
        }.getOrDefault("" to jsonText.take(180))
    }

    internal fun jsonQuote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) {
                    append("\\u%04x".format(ch.code))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    private fun qNullable(value: String?): String =
        if (value == null) "null" else jsonQuote(value)

    private fun q(value: String): String = jsonQuote(value)

    private fun str(map: Map<String, Any?>, key: String): String = map[key] as? String ?: ""
    private fun nullableStr(map: Map<String, Any?>, key: String): String? =
        (map[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }

    private fun boolVal(map: Map<String, Any?>, key: String): Boolean = map[key] as? Boolean ?: false
    private fun longVal(map: Map<String, Any?>, key: String): Long = (map[key] as? Number)?.toLong() ?: 0L
}

internal class SimpleJsonReader(private val text: String) {
    private var idx = 0

    private fun skipWs() {
        while (idx < text.length && text[idx].isWhitespace()) idx++
    }

    fun parseValue(): Any? {
        skipWs()
        if (idx >= text.length) error("Unexpected EOF")
        return when (val c = text[idx]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't', 'f' -> parseBoolean()
            'n' -> parseNull()
            '-', in '0'..'9' -> parseNumber()
            else -> error("Unexpected char '$c' at $idx")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        idx++
        val map = linkedMapOf<String, Any?>()
        skipWs()
        if (idx < text.length && text[idx] == '}') {
            idx++
            return map
        }
        while (true) {
            skipWs()
            val key = parseString()
            skipWs()
            require(idx < text.length && text[idx] == ':')
            idx++
            map[key] = parseValue()
            skipWs()
            if (idx < text.length && text[idx] == ',') {
                idx++
            } else {
                require(idx < text.length && text[idx] == '}')
                idx++
                return map
            }
        }
    }

    private fun parseArray(): List<Any?> {
        idx++
        val list = mutableListOf<Any?>()
        skipWs()
        if (idx < text.length && text[idx] == ']') {
            idx++
            return list
        }
        while (true) {
            list.add(parseValue())
            skipWs()
            if (idx < text.length && text[idx] == ',') {
                idx++
            } else {
                require(idx < text.length && text[idx] == ']')
                idx++
                return list
            }
        }
    }

    private fun parseString(): String {
        require(idx < text.length && text[idx] == '"')
        idx++
        val sb = StringBuilder()
        while (idx < text.length) {
            val ch = text[idx++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    val esc = text[idx++]
                    when (esc) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = text.substring(idx, idx + 4)
                            idx += 4
                            sb.append(hex.toInt(16).toChar())
                        }
                        else -> sb.append(esc)
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("Unterminated JSON string")
    }

    private fun parseBoolean(): Boolean {
        return if (text.startsWith("true", idx)) {
            idx += 4
            true
        } else if (text.startsWith("false", idx)) {
            idx += 5
            false
        } else {
            error("Invalid boolean")
        }
    }

    private fun parseNull(): Any? {
        require(text.startsWith("null", idx))
        idx += 4
        return null
    }

    private fun parseNumber(): Number {
        val start = idx
        if (text[idx] == '-') idx++
        while (idx < text.length && text[idx] in '0'..'9') idx++
        val isFloat = idx < text.length && (text[idx] == '.' || text[idx] == 'e' || text[idx] == 'E')
        if (isFloat) {
            while (idx < text.length && (text[idx] in '0'..'9' || text[idx] in ".eE+-")) idx++
            return text.substring(start, idx).toDouble()
        }
        return text.substring(start, idx).toLong()
    }
}

class HttpUrlConnectionSupabaseEmployeeClient(
    private val accessTokenProvider: () -> String? = { null },
    private val photoClient: HttpUrlConnectionSupabaseClient = HttpUrlConnectionSupabaseClient(accessTokenProvider)
) : SupabaseEmployeeTransport {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 18_000
        private const val UPSERT_BATCH_SIZE = 50
    }

    override fun isConfigured(): Boolean = SupabaseConfig.isConfigured

    override fun inspectDatabaseHealth(): Result<SupabaseDatabaseHealth> = runCatching {
        requireConfigured()
        val empProbe = probeTable("employees")
        val photosProbe = probeTable("employee_photos")
        val historyProbe = probeTable("status_history")
        val storageResult = runCatching {
            photoClient.listAllStorageObjectsAcrossCandidateBuckets()
        }

        val configuredRaw = SupabaseConfig.bucket

        SupabaseDatabaseHealth(
            isConfigured = true,
            baseUrl = SupabaseConfig.baseUrl,
            targetBucket = SupabaseConfig.effectiveBucket,
            configuredBucketRaw = configuredRaw,
            bucketMismatchDetected = false,
            employeesTable = empProbe,
            employeePhotosTable = photosProbe,
            statusHistoryTable = historyProbe,
            storageObjectsFound = storageResult.getOrDefault(emptyList()).size,
            storageAccessible = storageResult.isSuccess,
            storageError = storageResult.exceptionOrNull()?.message
        )
    }

    private fun probeTable(tableName: String): SupabaseTableProbe {
        val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/$tableName?select=employee_id&limit=1000"
        val conn = openConnection(endpoint, "GET").apply {
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Prefer", "count=exact")
        }
        return try {
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val contentRangeCount = parseTotalFromContentRange(conn.getHeaderField("Content-Range"))
                val sampledCount = contentRangeCount ?: runCatching {
                    @Suppress("UNCHECKED_CAST")
                    (SimpleJsonReader(body.trim()).parseValue() as? List<Any?>)?.size ?: 0
                }.getOrDefault(0)
                SupabaseTableProbe(
                    tableName = tableName,
                    exists = true,
                    rowCountSampled = sampledCount,
                    httpCode = code
                )
            } else {
                val errBody = readErrorBody(conn)
                val (errCode, errMsg) = SupabaseEmployeeMapper.parsePostgrestError(errBody)
                SupabaseTableProbe(
                    tableName = tableName,
                    exists = false,
                    rowCountSampled = 0,
                    httpCode = code,
                    errorCode = errCode.ifBlank { if (code == 404) "PGRST205" else "HTTP_$code" },
                    errorMessage = errMsg.ifBlank { errBody.take(180) }
                )
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseTotalFromContentRange(header: String?): Int? {
        if (header.isNullOrBlank()) return null
        val totalStr = header.substringAfter('/', "").trim()
        return totalStr.toIntOrNull()
    }

    override fun fetchAllEmployees(): Result<List<SupabaseEmployeeRecord>> = runCatching {
        requireConfigured()
        val all = mutableListOf<SupabaseEmployeeRecord>()
        var offset = 0
        val pageSize = 1000
        while (true) {
            val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/employees?select=*&order=employee_id.asc&limit=$pageSize&offset=$offset"
            val conn = openConnection(endpoint, "GET").apply {
                setRequestProperty("Accept", "application/json")
            }
            val page = try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    val err = readErrorBody(conn)
                    error("Supabase employees query failed (HTTP $code): $err")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                SupabaseEmployeeMapper.parseEmployeesArray(body)
            } finally {
                conn.disconnect()
            }
            all.addAll(page)
            if (page.size < pageSize) break
            offset += pageSize
        }
        all
    }

    override fun upsertEmployees(records: List<SupabaseEmployeeRecord>): Result<Unit> = runCatching {
        requireConfigured()
        if (records.isEmpty()) return@runCatching
        records.chunked(UPSERT_BATCH_SIZE).forEach { chunk ->
            val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/employees?on_conflict=employee_id"
            val payload = SupabaseEmployeeMapper.toEmployeesUpsertJson(chunk).toByteArray(Charsets.UTF_8)
            postJson(
                endpoint = endpoint,
                payload = payload,
                prefer = "resolution=merge-duplicates,return=minimal",
                contextLabel = "employees upsert"
            )
        }
    }

    override fun deleteEmployee(employeeId: String): Result<Unit> = runCatching {
        requireConfigured()
        val encodedId = URLEncoder.encode(employeeId.trim(), Charsets.UTF_8.name())
        deleteEndpoint("${SupabaseConfig.baseUrl}/rest/v1/employees?employee_id=eq.$encodedId", "employee delete")
        deleteEndpoint("${SupabaseConfig.baseUrl}/rest/v1/status_history?employee_id=eq.$encodedId", "history delete")
        deleteEndpoint("${SupabaseConfig.baseUrl}/rest/v1/employee_photos?employee_id=eq.$encodedId", "photo ref delete")
    }

    override fun fetchAllStatusHistory(): Result<List<SupabaseHistoryRecord>> = runCatching {
        requireConfigured()
        val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/status_history?select=*&order=changed_at.desc&limit=5000"
        val conn = openConnection(endpoint, "GET").apply {
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = readErrorBody(conn)
                error("Supabase status_history query failed (HTTP $code): $err")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            SupabaseEmployeeMapper.parseStatusHistoryArray(body)
        } finally {
            conn.disconnect()
        }
    }

    override fun upsertStatusHistory(records: List<SupabaseHistoryRecord>): Result<Unit> = runCatching {
        requireConfigured()
        if (records.isEmpty()) return@runCatching
        records.chunked(UPSERT_BATCH_SIZE).forEach { chunk ->
            val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/status_history?on_conflict=employee_id,changed_at,new_status"
            val payload = SupabaseEmployeeMapper.toStatusHistoryUpsertJson(chunk).toByteArray(Charsets.UTF_8)
            postJson(
                endpoint = endpoint,
                payload = payload,
                prefer = "resolution=ignore-duplicates,return=minimal",
                contextLabel = "status_history upsert"
            )
        }
    }

    override fun upsertPhotoReferencesBatch(records: List<RemotePhotoRecord>): Result<Unit> = runCatching {
        requireConfigured()
        if (records.isEmpty()) return@runCatching
        records.chunked(UPSERT_BATCH_SIZE).forEach { chunk ->
            val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/employee_photos?on_conflict=employee_id"
            val payload = SupabaseEmployeeMapper.toPhotoReferencesUpsertJson(chunk).toByteArray(Charsets.UTF_8)
            postJson(
                endpoint = endpoint,
                payload = payload,
                prefer = "resolution=merge-duplicates,return=minimal",
                contextLabel = "employee_photos upsert"
            )
        }
    }

    override fun listBucketPhotos(): Result<List<RemotePhotoRecord>> = runCatching {
        requireConfigured()
        photoClient.listAllStorageObjectsAcrossCandidateBuckets()
    }

    override fun fetchSectionProfiles(): Result<List<SupabaseSectionProfileRecord>> = runCatching {
        requireConfigured()
        val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/section_profiles?select=*&order=display_order.asc&limit=50"
        val conn = openConnection(endpoint, "GET").apply {
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                SupabaseEmployeeMapper.parseSectionProfilesArray(body)
            } else if (code == 404) {
                // Table not yet created via schema.sql; return special error so sync stays non-blocking
                error("PGRST205_SECTION_PROFILES")
            } else {
                val err = readErrorBody(conn)
                error("Supabase section_profiles query failed (HTTP $code): $err")
            }
        } finally {
            conn.disconnect()
        }
    }

    override fun upsertSectionProfiles(records: List<SupabaseSectionProfileRecord>): Result<Unit> = runCatching {
        requireConfigured()
        if (records.isEmpty()) return@runCatching
        val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/section_profiles?on_conflict=slot_key"
        val payload = SupabaseEmployeeMapper.toSectionProfilesUpsertJson(records).toByteArray(Charsets.UTF_8)
        postJson(
            endpoint = endpoint,
            payload = payload,
            prefer = "resolution=merge-duplicates,return=minimal",
            contextLabel = "section_profiles upsert"
        )
    }

    private fun postJson(
        endpoint: String,
        payload: ByteArray,
        prefer: String,
        contextLabel: String
    ) {
        val conn = openConnection(endpoint, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Prefer", prefer)
            setFixedLengthStreamingMode(payload.size)
        }
        try {
            conn.outputStream.use { out ->
                out.write(payload)
                out.flush()
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = readErrorBody(conn)
                error("Supabase $contextLabel failed (HTTP $code): $errBody")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun deleteEndpoint(endpoint: String, contextLabel: String) {
        val conn = openConnection(endpoint, "DELETE")
        try {
            val code = conn.responseCode
            if (code !in 200..299 && code != 404) {
                val errBody = readErrorBody(conn)
                error("Supabase $contextLabel failed (HTTP $code): $errBody")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnection(urlStr: String, method: String): HttpURLConnection {
        val url = URL(urlStr)
        require(url.protocol.equals("https", ignoreCase = true)) {
            "Supabase URL must use HTTPS."
        }
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Connection", "Keep-Alive")
            setRequestProperty("apikey", SupabaseConfig.anonKey)
            SupabaseConfig.resolveAuthorizationHeader(accessTokenProvider())?.let { auth ->
                setRequestProperty("Authorization", auth)
            }
        }
    }

    private fun readErrorBody(conn: HttpURLConnection): String {
        return runCatching {
            conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(240) }.orEmpty()
        }.getOrDefault("")
    }

    private fun requireConfigured() {
        check(SupabaseConfig.isConfigured) {
            "Supabase is not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY in Secrets."
        }
    }
}
