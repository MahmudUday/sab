package com.example

import com.example.data.local.EmployeeDao
import com.example.data.local.InitialEmployeeSeed
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmployeeSyncAction
import com.example.data.model.EmploymentStatus
import com.example.data.model.PendingEmployeeSyncEntity
import com.example.data.model.PendingPhotoSyncEntity
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.SectionProfileEntity
import com.example.data.model.SectionSlot
import com.example.data.model.StatusHistoryEntity
import com.example.data.remote.OwnerSession
import com.example.data.remote.PostgresChangeEvent
import com.example.data.remote.RealtimeOperation
import com.example.data.remote.RealtimeServerFrame
import com.example.data.remote.RemotePhotoRecord
import com.example.data.remote.SupabaseAuthJsonMapper
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabaseDatabaseHealth
import com.example.data.remote.SupabaseEmployeeMapper
import com.example.data.remote.SupabaseEmployeeRecord
import com.example.data.remote.SupabaseEmployeeTransport
import com.example.data.remote.SupabaseHistoryRecord
import com.example.data.remote.SupabasePayloadMapper
import com.example.data.remote.SupabasePhotoTransport
import com.example.data.remote.SupabaseRealtimeProtocol
import com.example.data.remote.SupabaseSectionProfileRecord
import com.example.data.remote.SupabaseTableProbe
import com.example.data.repository.EmployeeCloudSyncEngine
import com.example.data.repository.RealtimeApplyOutcome
import com.example.data.repository.VerifiedRosterSyncEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class SupabaseEmployeeSyncTest {

    private lateinit var fakeDao: InMemorySyncDao
    private lateinit var fakeEmployeeTransport: FakeSupabaseEmployeeTransport
    private lateinit var fakePhotoTransport: FakePhotoRefTransport
    private var online = true

    @Before
    fun setUp() {
        fakeDao = InMemorySyncDao()
        fakeEmployeeTransport = FakeSupabaseEmployeeTransport()
        fakePhotoTransport = FakePhotoRefTransport()
        online = true
    }

    private fun createEngine(canWriteToCloud: () -> Boolean = { true }): EmployeeCloudSyncEngine {
        return EmployeeCloudSyncEngine(
            employeeDao = fakeDao,
            transport = fakeEmployeeTransport,
            photoTransport = fakePhotoTransport,
            isOnline = { online },
            canWriteToCloud = canWriteToCloud,
            localFileExists = { false }
        )
    }

    private suspend fun seedAll56VerifiedLocally() {
        val plan = VerifiedRosterSyncEngine.buildSyncPlan(
            verifiedRecords = InitialEmployeeSeed.verifiedRecords,
            existingEmployees = emptyList(),
            overwriteConflicts = false,
            nowTimestamp = 1_000L
        )
        fakeDao.applyVerifiedRosterSyncAtomic(
            toInsert = plan.toInsert,
            toUpdate = plan.toUpdate,
            historyEntries = plan.historyToInsert
        )
    }

    @Test
    fun mapperPreservesTextPhonesSpecialCharactersAndStatusesRoundTrip() {
        val sample = listOf(
            SupabaseEmployeeRecord(
                employeeId = "237",
                fullName = "Anower Hossain",
                designation = "Tech Leader",
                department = "Electroplating",
                teamName = "Barrel Line A",
                reportingPersonName = "Mr. Rahman",
                customFieldsJson = "{\\\"Blood Group\\\":\\\"B+\\\",\\\"Emergency Contact\\\":\\\"01800000000\\\"}",
                contactNumber = "01861748157",
                joiningDate = "2018-05-01",
                remarks = "Line \"A\" supervisor\nNight shift",
                status = EmploymentStatus.ACTIVE,
                photoUrl = "https://biwupcbrgkpvjpjrazly.supabase.co/storage/v1/object/public/employee-photos/237.jpg",
                photoStoragePath = "237.jpg",
                photoHash = "abcdef123456",
                photoUpdatedAt = 5000L,
                createdAt = 1000L,
                updatedAt = 6000L
            ),
            SupabaseEmployeeRecord(
                employeeId = "468",
                fullName = "Md. Parvez",
                designation = "Junior Operator",
                contactNumber = "0162152654",
                joiningDate = "2023-07-10",
                status = EmploymentStatus.RESIGNED,
                leavingDate = "2026-01-15",
                departureRemarks = "Personal",
                createdAt = 1001L,
                updatedAt = 7000L
            )
        )

        val json = SupabaseEmployeeMapper.toEmployeesUpsertJson(sample)
        val parsed = SupabaseEmployeeMapper.parseEmployeesArray(json)

        assertEquals(2, parsed.size)
        assertEquals("Barrel Line A", parsed[0].teamName)
        assertEquals("Mr. Rahman", parsed[0].reportingPersonName)
        assertEquals("{\\\"Blood Group\\\":\\\"B+\\\",\\\"Emergency Contact\\\":\\\"01800000000\\\"}", parsed[0].customFieldsJson)
        assertEquals("01861748157", parsed[0].contactNumber)
        assertEquals("Line \"A\" supervisor\nNight shift", parsed[0].remarks)
        assertEquals(EmploymentStatus.RESIGNED, parsed[1].status)
        assertEquals("0162152654", parsed[1].contactNumber)
        assertEquals("2026-01-15", parsed[1].leavingDate)
    }

    @Test
    fun diagnosesMissingPostgresTablesWithoutLosingLocalPendingQueue() = runBlocking {
        seedAll56VerifiedLocally()
        fakeDao.upsertPendingEmployeeSync(
            PendingEmployeeSyncEntity("237", EmployeeSyncAction.UPSERT, enqueuedAt = 5000L)
        )
        fakeEmployeeTransport.employeesTableExists = false
        fakeEmployeeTransport.employeePhotosTableExists = false
        fakeEmployeeTransport.statusHistoryTableExists = false
        fakeEmployeeTransport.bucketPhotos.add(
            RemotePhotoRecord(
                employeeId = "237",
                photoUrl = "https://supabase.test/storage/v1/object/public/employee-photos/237.jpg",
                storagePath = "237.jpg",
                photoHash = "",
                updatedAt = 0L
            )
        )

        val report = createEngine().syncWithSupabase(isInitialInstallPull = true)

        assertFalse(report.schemaHealthy)
        assertEquals(
            listOf("public.employees", "public.employee_photos", "public.status_history"),
            report.missingTables
        )
        assertEquals(0, report.migratedToCloudCount)
        assertEquals(1, report.storagePhotosFoundCount)
        assertEquals(1, report.pendingEmployeeQueueRemaining)
        assertEquals(56, report.localEmployeesAfter)
        assertTrue(report.errorMessage?.contains("PGRST205") == true)
    }

    @Test
    fun migratesAll56RecordsLinksStoragePhotosByIdAndNeverOverwritesExistingRemoteRecords() = runBlocking {
        seedAll56VerifiedLocally()

        // Simulate 1 pre-existing valid edited employee already in Supabase (ID 381 Resigned with custom phone)
        fakeEmployeeTransport.remoteEmployees["381"] = SupabaseEmployeeRecord(
            employeeId = "381",
            fullName = "Md.Jahid Hossen",
            designation = "Sr.Leader",
            department = "Electroplating",
            contactNumber = "01999888777",
            joiningDate = "2019-03-01",
            status = EmploymentStatus.RESIGNED,
            leavingDate = "2025-12-31",
            departureRemarks = "Relocated",
            createdAt = 100L,
            updatedAt = 9_999L
        )
        // Simulate Storage bucket "employee-photos" containing root & nested photos, plus 1 unmatched file
        fakeEmployeeTransport.bucketPhotos.addAll(
            listOf(
                RemotePhotoRecord(
                    employeeId = "237",
                    photoUrl = "https://supabase.test/storage/v1/object/public/employee-photos/237.jpg",
                    storagePath = "237.jpg",
                    photoHash = "",
                    updatedAt = 0L
                ),
                RemotePhotoRecord(
                    employeeId = "4849",
                    photoUrl = "https://supabase.test/storage/v1/object/public/employee-photos/employees/4849/hash4849.jpg",
                    storagePath = "employees/4849/hash4849.jpg",
                    photoHash = "hash4849",
                    updatedAt = 0L
                ),
                RemotePhotoRecord(
                    employeeId = "99999",
                    photoUrl = "https://supabase.test/storage/v1/object/public/employee-photos/99999.jpg",
                    storagePath = "99999.jpg",
                    photoHash = "",
                    updatedAt = 0L
                )
            )
        )

        val report = createEngine().syncWithSupabase(isInitialInstallPull = true)

        assertTrue(report.schemaHealthy)
        assertEquals(1, report.remoteEmployeesBefore)
        assertEquals(55, report.migratedToCloudCount)
        assertEquals(56, report.remoteEmployeesAfter)
        assertEquals(56, fakeEmployeeTransport.remoteEmployees.size)
        assertEquals(56, fakeDao.getAllEmployeesOnce().size)

        // Verify 381 existing valid remote state was NOT overwritten by bundled seed and instead pulled locally
        val remote381 = fakeEmployeeTransport.remoteEmployees["381"]!!
        assertEquals(EmploymentStatus.RESIGNED, remote381.status)
        assertEquals("01999888777", remote381.contactNumber)
        val local381 = fakeDao.getEmployeeById("381")!!
        assertEquals(EmploymentStatus.RESIGNED, local381.status)
        assertEquals("01999888777", local381.contactNumber)
        assertEquals("2025-12-31", local381.leavingDate)

        // Verify photos matched by Employee ID linked in both Supabase and Room, without duplicating employees
        val remote237 = fakeEmployeeTransport.remoteEmployees["237"]!!
        val remote4849 = fakeEmployeeTransport.remoteEmployees["4849"]!!
        assertEquals("https://supabase.test/storage/v1/object/public/employee-photos/237.jpg", remote237.photoUrl)
        assertEquals("https://supabase.test/storage/v1/object/public/employee-photos/employees/4849/hash4849.jpg", remote4849.photoUrl)
        assertEquals(remote237.photoUrl, fakeDao.getEmployeeById("237")?.remotePhotoUrl)
        assertEquals(PhotoSyncStatus.SYNCED, fakeDao.getEmployeeById("4849")?.photoSyncStatus)
        assertNull(fakeEmployeeTransport.remoteEmployees["99999"])
        assertEquals(listOf("99999 (99999.jpg)"), report.unmatchedPhotoFiles)
    }

    @Test
    fun futureAdditionsEditsDeletesAndReinstallRecoveryPreserveSourceOfTruth() = runBlocking {
        seedAll56VerifiedLocally()
        createEngine().syncWithSupabase(isInitialInstallPull = true)
        assertEquals(56, fakeEmployeeTransport.remoteEmployees.size)

        // Owner adds employee 5001, updates 237 contact & joining date, and deletes 1 employee while offline
        online = false
        val newEmp = EmployeeEntity(
            employeeId = "5001",
            fullName = "Kamrul Islam",
            designation = "Plating Helper",
            department = "Electroplating",
            contactNumber = "01711223344",
            joiningDate = "2026-02-01",
            status = EmploymentStatus.ACTIVE,
            createdAt = 50_000L,
            updatedAt = 50_000L
        )
        fakeDao.addEmployeeWithHistory(
            newEmp,
            StatusHistoryEntity(
                employeeId = "5001",
                previousStatus = null,
                newStatus = EmploymentStatus.ACTIVE,
                effectiveDate = "2026-02-01",
                remarks = "Added",
                changedAt = 50_000L
            )
        )
        val emp237Edited = fakeDao.getEmployeeById("237")!!.copy(
            contactNumber = "01700999888",
            joiningDate = "2018-06-01",
            updatedAt = 51_000L
        )
        fakeDao.saveEditedEmployeeAtomic("237", emp237Edited, null)
        fakeDao.deleteEmployeeWithHistory("4974")

        val offlineReport = createEngine().syncWithSupabase(isInitialInstallPull = false)
        assertTrue(offlineReport.isOffline)
        assertEquals(3, offlineReport.pendingEmployeeQueueRemaining)

        // Device comes online -> pushes add, edit, and delete cleanly
        online = true
        val pushReport = createEngine().syncWithSupabase(isInitialInstallPull = false)
        assertTrue(pushReport.isFullySynced)
        assertEquals(0, pushReport.pendingEmployeeQueueRemaining)
        assertEquals(56, pushReport.remoteEmployeesAfter) // 56 - 1 deleted + 1 added = 56
        assertNotNull(fakeEmployeeTransport.remoteEmployees["5001"])
        assertNull(fakeEmployeeTransport.remoteEmployees["4974"])
        assertEquals("01700999888", fakeEmployeeTransport.remoteEmployees["237"]?.contactNumber)

        // Simulate complete APK reinstall on a blank device (empty Room database)
        val freshDao = InMemorySyncDao()
        val freshEngine = EmployeeCloudSyncEngine(
            employeeDao = freshDao,
            transport = fakeEmployeeTransport,
            photoTransport = fakePhotoTransport,
            isOnline = { true },
            localFileExists = { false }
        )
        val recoveryReport = freshEngine.syncWithSupabase(isInitialInstallPull = true)

        assertEquals(56, recoveryReport.pulledToDeviceCount)
        assertEquals(56, freshDao.getAllEmployeesOnce().size)
        assertEquals("Kamrul Islam", freshDao.getEmployeeById("5001")?.fullName)
        assertEquals("01700999888", freshDao.getEmployeeById("237")?.contactNumber)
        assertNull(freshDao.getEmployeeById("4974"))
    }

    @Test
    fun diagnosesPermissionOrAuthErrorsDistinctlyFromMissingTables() = runBlocking {
        seedAll56VerifiedLocally()
        fakeDao.upsertPendingEmployeeSync(
            PendingEmployeeSyncEntity("237", EmployeeSyncAction.UPSERT, enqueuedAt = 5000L)
        )
        fakeEmployeeTransport.employeesTableHttpCode = 403
        fakeEmployeeTransport.employeesTableExists = false

        val report = createEngine().syncWithSupabase(isInitialInstallPull = true)

        assertTrue(report.permissionDenied)
        assertFalse(report.schemaHealthy)
        assertFalse(report.isFullySynced)
        assertTrue(report.missingTables.isEmpty())
        assertTrue(report.errorMessage?.contains("403") == true)
        assertEquals(1, report.pendingEmployeeQueueRemaining)
    }

    @Test
    fun postUploadVerificationDetectsMissingRecordAndEmitsProgress() = runBlocking {
        seedAll56VerifiedLocally()
        val progressStages = mutableListOf<String>()

        // Simulate transport dropping ID 4974 silently on upsert
        fakeEmployeeTransport.dropOnUpsertIds.add("4974")

        val report = createEngine().syncWithSupabase(
            isInitialInstallPull = true,
            onProgress = { p -> progressStages.add(p.stage) }
        )

        assertTrue(progressStages.isNotEmpty())
        assertTrue(progressStages.any { it.contains("Verifying", ignoreCase = true) })
        assertFalse(report.verificationPassed)
        assertFalse(report.isFullySynced)
        assertEquals(55, report.remoteEmployeesAfter)
        assertTrue(report.verificationMessage.contains("4974"))
    }

    @Test
    fun storageListPureKotlinParserHandlesRootAndNestedFoldersWithoutOrgJson() {
        val sampleListJson = """
            [
              {"name": "employees", "id": null},
              {"name": "237.jpg", "id": "obj-1"},
              {"name": ".emptyFolderPlaceholder", "id": "obj-2"}
            ]
        """.trimIndent()
        val folders = com.example.data.remote.SupabasePayloadMapper.extractSubfolderNames(sampleListJson)
        assertEquals(listOf("employees"), folders)

        val parsedRoot = com.example.data.remote.SupabasePayloadMapper.parseStorageListObjectNames(
            jsonText = sampleListJson,
            prefix = ""
        ) { path -> "https://supabase.test/storage/v1/object/public/employee-photos/$path" }

        assertEquals(1, parsedRoot.size)
        assertEquals("237", parsedRoot[0].employeeId)
        assertEquals("237.jpg", parsedRoot[0].storagePath)
    }

    @Test
    fun publishableKeyOmitsBearerWhenSignedOutAndUsesOwnerJwtWhenSignedIn() {
        val pubKey = "sb_publishable_example123456"
        val ownerJwt = "eyJhbGciOiJIUzI1NiJ9.owner.signature"
        val legacyAnonJwt = "eyJhbGciOiJIUzI1NiJ9.anon.signature"

        assertTrue(SupabaseConfig.isPublishableKey(pubKey))
        assertFalse(SupabaseConfig.isPublishableKey(legacyAnonJwt))

        // Public read-only with sb_publishable_ -> no Authorization header (apikey only)
        assertNull(SupabaseConfig.resolveAuthorizationHeader(ownerAccessToken = null, projectKey = pubKey))
        assertNull(SupabaseConfig.resolveAuthorizationHeader(ownerAccessToken = "   ", projectKey = pubKey))

        // Authenticated Owner with sb_publishable_ -> Bearer <ownerJwt>
        assertEquals(
            "Bearer $ownerJwt",
            SupabaseConfig.resolveAuthorizationHeader(ownerAccessToken = ownerJwt, projectKey = pubKey)
        )

        // Legacy anon JWT fallback without session
        assertEquals(
            "Bearer $legacyAnonJwt",
            SupabaseConfig.resolveAuthorizationHeader(ownerAccessToken = null, projectKey = legacyAnonJwt)
        )

        // Canonical bucket name enforced
        assertEquals("employee-photos", SupabaseConfig.effectiveBucket)
    }

    @Test
    fun authJsonMapperParsesSessionErrorsAndExpirySafely() {
        val sessionJson = """
            {
              "access_token": "jwt.token.value",
              "refresh_token": "refresh_123",
              "expires_in": 3600,
              "expires_at": 1800000000,
              "user": {
                "id": "uuid-owner-1",
                "email": "owner@sab.example"
              }
            }
        """.trimIndent()

        val parsed = SupabaseAuthJsonMapper.parseSession(sessionJson, fallbackEmail = "fallback@sab.example", nowEpochSec = 1799996400L)
        assertNotNull(parsed)
        assertEquals("jwt.token.value", parsed!!.accessToken)
        assertEquals("refresh_123", parsed.refreshToken)
        assertEquals("uuid-owner-1", parsed.userId)
        assertEquals("owner@sab.example", parsed.email)
        assertFalse(parsed.isExpiredOrNearExpiry(nowEpochSec = 1799999000L))
        assertTrue(parsed.isExpiredOrNearExpiry(nowEpochSec = 1799999950L))

        val invalidCredMsg = SupabaseAuthJsonMapper.parseAuthErrorMessage(
            """{"error_code":"invalid_credentials","msg":"Invalid login credentials"}""",
            httpCode = 400
        )
        assertEquals("Invalid email or password.", invalidCredMsg)
        assertEquals(true, SupabaseAuthJsonMapper.parseBooleanRpcResponse("true"))
        assertEquals(false, SupabaseAuthJsonMapper.parseBooleanRpcResponse("false"))
        assertNull(SupabaseAuthJsonMapper.parseBooleanRpcResponse("unexpected"))
    }

    @Test
    fun readOnlySyncPullsCloudUpdatesWithoutUploadingOrDeletingLocalRecords() = runBlocking {
        seedAll56VerifiedLocally()
        // Pre-populate cloud with 1 updated record and 1 new record from owner
        fakeEmployeeTransport.remoteEmployees["237"] = SupabaseEmployeeRecord(
            employeeId = "237",
            fullName = "Anower Hossain",
            designation = "Senior Tech Leader",
            department = "Electroplating",
            contactNumber = "01861748157",
            joiningDate = "2018-05-01",
            status = EmploymentStatus.ACTIVE,
            createdAt = 1000L,
            updatedAt = 9_999L
        )
        fakeEmployeeTransport.remoteEmployees["5001"] = SupabaseEmployeeRecord(
            employeeId = "5001",
            fullName = "Cloud Only Worker",
            designation = "Operator",
            department = "Electroplating",
            contactNumber = "01711112222",
            joiningDate = "2026-02-01",
            status = EmploymentStatus.ACTIVE,
            createdAt = 9_000L,
            updatedAt = 9_999L
        )
        // Queue a pending local change that must NOT be pushed when signed out
        fakeDao.upsertPendingEmployeeSync(PendingEmployeeSyncEntity("4974", EmployeeSyncAction.UPSERT, enqueuedAt = 5_000L))

        val report = createEngine(canWriteToCloud = { false }).syncWithSupabase(isInitialInstallPull = false)

        assertTrue(report.readOnlyMode)
        assertEquals(0, report.migratedToCloudCount)
        assertEquals(0, report.pushedDeletesCount)
        assertFalse(fakeEmployeeTransport.remoteEmployees.containsKey("4974"))
        // Pending queue preserved for later owner sign-in
        assertEquals(1, report.pendingEmployeeQueueRemaining)
        // Local 56 + 1 cloud record = 57 preserved safely and cloud update pulled
        assertEquals(57, fakeDao.getAllEmployeesOnce().size)
        assertEquals("Senior Tech Leader", fakeDao.getEmployeeById("237")?.designation)
        assertNotNull(fakeDao.getEmployeeById("5001"))
    }

    @Test
    fun sectionSlotDefaultProfilesAreStrictlyEmptyAndPreserveOrder() {
        val defaults = SectionSlot.defaultEmptyProfiles(now = 1234L)
        assertEquals(3, defaults.size)
        assertEquals(listOf("chinese_boss_01", "chinese_boss_02", "supervisor"), defaults.map { it.slotKey })
        assertEquals(listOf("Chinese Boss 01", "Chinese Boss 02", "Supervisor"), defaults.map { it.slotTitle })
        defaults.forEach { profile ->
            assertFalse(profile.isAssigned)
            assertEquals("", profile.fullName)
            assertEquals("", profile.designation)
            assertEquals("", profile.department)
            assertEquals("", profile.contactInfo)
            assertEquals("", profile.remarks)
            assertNull(profile.photoPath)
            assertNull(profile.remotePhotoUrl)
        }
    }

    @Test
    fun sectionProfilesMapperAndStoragePathHelperWorkCleanly() {
        assertNull(SupabasePayloadMapper.extractEmployeeIdFromStoragePath("sections/chinese_boss_01/abc123.jpg"))
        assertNull(SupabasePayloadMapper.extractEmployeeIdFromStoragePath("sections/supervisor/photo.png"))
        assertEquals("237", SupabasePayloadMapper.extractEmployeeIdFromStoragePath("employees/237/hash.jpg"))
        assertEquals(
            "sections/chinese_boss_01/abcdef12.jpg",
            SupabaseConfig.buildSectionObjectPath("chinese_boss_01", "abcdef12")
        )

        val records = listOf(
            SupabaseSectionProfileRecord(
                slotKey = "chinese_boss_01",
                slotTitle = "Chinese Boss 01",
                displayOrder = 1,
                fullName = "Chen Wei",
                designation = "Factory Director",
                department = "Management",
                contactInfo = "01700001111",
                remarks = "Line \"A\" Lead\nDay Shift",
                photoUrl = "https://supabase.test/storage/v1/object/public/employee-photos/sections/chinese_boss_01/h1.jpg",
                photoStoragePath = "sections/chinese_boss_01/h1.jpg",
                photoHash = "h1",
                photoUpdatedAt = 1000L,
                updatedAt = 2000L
            )
        )
        val json = SupabaseEmployeeMapper.toSectionProfilesUpsertJson(records)
        val parsed = SupabaseEmployeeMapper.parseSectionProfilesArray(json)
        assertEquals(1, parsed.size)
        assertEquals("chinese_boss_01", parsed[0].slotKey)
        assertEquals("Chen Wei", parsed[0].fullName)
        assertEquals("Line \"A\" Lead\nDay Shift", parsed[0].remarks)
        assertEquals("h1", parsed[0].photoHash)
    }

    @Test
    fun syncEngineSyncsSectionProfilesAndHandlesMissingRemoteTableGracefully() = runBlocking {
        seedAll56VerifiedLocally()
        fakeDao.insertSectionProfilesIgnore(SectionSlot.defaultEmptyProfiles(now = 100L))
        fakeDao.upsertSectionProfile(
            SectionProfileEntity(
                slotKey = SectionSlot.SUPERVISOR.slotKey,
                slotTitle = SectionSlot.SUPERVISOR.slotTitle,
                displayOrder = SectionSlot.SUPERVISOR.displayOrder,
                fullName = "Tariq Hasan",
                designation = "Floor Supervisor",
                department = "Electroplating",
                contactInfo = "01811223344",
                updatedAt = 5000L,
                pendingSync = true
            )
        )

        // Remote has Chinese Boss 01 updated already
        fakeEmployeeTransport.remoteSectionProfiles["chinese_boss_01"] = SupabaseSectionProfileRecord(
            slotKey = "chinese_boss_01",
            slotTitle = "Chinese Boss 01",
            displayOrder = 1,
            fullName = "Lin Ming",
            designation = "Plant Director",
            updatedAt = 6000L
        )

        val report = createEngine().syncWithSupabase(isInitialInstallPull = true)
        assertTrue(report.isFullySynced)
        assertTrue(report.sectionProfilesTableAvailable)
        assertEquals(2, report.sectionProfilesSyncedCount)
        assertEquals("Tariq Hasan", fakeEmployeeTransport.remoteSectionProfiles["supervisor"]?.fullName)
        assertNull(fakeEmployeeTransport.remoteSectionProfiles["chinese_boss_02"])
        assertEquals("Lin Ming", fakeDao.getSectionProfile("chinese_boss_01")?.fullName)
        assertFalse(fakeDao.getSectionProfile("supervisor")?.pendingSync ?: true)

        // Now verify missing remote section_profiles table does not break employee sync
        fakeEmployeeTransport.sectionProfilesTableExists = false
        val fallbackReport = createEngine().syncWithSupabase(isInitialInstallPull = false)
        assertTrue(fallbackReport.isFullySynced)
        assertFalse(fallbackReport.sectionProfilesTableAvailable)
    }

    @Test
    fun pullEssentialCloudRosterFirstCommitsEmployeesUrlsAndSectionsWithoutBucketCrawl() = runBlocking {
        fakeDao.insertSectionProfilesIgnore(SectionSlot.defaultEmptyProfiles(now = 100L))
        fakeEmployeeTransport.remoteEmployees["237"] = SupabaseEmployeeRecord(
            employeeId = "237",
            fullName = "Anower Hossain",
            designation = "Tech Leader",
            contactNumber = "01861748157",
            photoUrl = "https://supabase.test/storage/v1/object/public/employee-photos/employees/237/hash237.jpg",
            photoHash = "hash237",
            photoUpdatedAt = 5000L,
            updatedAt = 9000L
        )
        fakeEmployeeTransport.remoteSectionProfiles["chinese_boss_01"] = SupabaseSectionProfileRecord(
            slotKey = "chinese_boss_01",
            slotTitle = "Chinese Boss 01",
            displayOrder = 1,
            fullName = "Lin Ming",
            updatedAt = 9000L
        )

        val res = createEngine(canWriteToCloud = { false }).pullEssentialCloudRosterFirst()
        assertTrue(res.isSuccess)
        val summary = res.getOrThrow()
        assertEquals(1, summary.remoteEmployeesCount)
        assertEquals(1, summary.pulledToDeviceCount)
        assertEquals(1, summary.linkedRemotePhotosCount)
        assertEquals(1, summary.sectionProfilesSyncedCount)

        val emp = fakeDao.getEmployeeById("237")!!
        assertEquals("https://supabase.test/storage/v1/object/public/employee-photos/employees/237/hash237.jpg", emp.remotePhotoUrl)
        assertEquals("Lin Ming", fakeDao.getSectionProfile("chinese_boss_01")?.fullName)
    }

    @Test
    fun realtimeProtocolParsesFramesAndSyncEngineAppliesChangesWithEchoAndQueueGuards() = runBlocking {
        val wsUrl = SupabaseRealtimeProtocol.buildWebSocketUrl(
            baseUrl = "https://example.supabase.co/",
            apiKey = "sb_publishable_abc"
        )
        assertEquals("wss://example.supabase.co/realtime/v1/websocket?apikey=sb_publishable_abc&vsn=1.0.0", wsUrl)

        val joinJson = SupabaseRealtimeProtocol.buildJoinFrame(ref = "1", accessToken = "jwt-owner")
        assertTrue(joinJson.contains("\"event\":\"phx_join\""))
        assertTrue(joinJson.contains("\"access_token\":\"jwt-owner\""))

        val insertFrame = SupabaseRealtimeProtocol.parseServerFrame(
            """
            {
              "topic": "realtime:public",
              "event": "postgres_changes",
              "payload": {
                "data": {
                  "table": "employees",
                  "type": "INSERT",
                  "record": {
                    "employee_id": "6101",
                    "full_name": "Rahim Uddin",
                    "designation": "QC Lead",
                    "department": "QC",
                    "status": "ACTIVE",
                    "updated_at": 10000
                  }
                }
              }
            }
            """.trimIndent()
        ) as RealtimeServerFrame.PostgresChange

        val engine = createEngine()
        val now = System.currentTimeMillis()

        // 1. Echo within 4s window is ignored
        val echoOutcome = engine.applyRealtimeEvent(
            event = insertFrame.event.copy(record = insertFrame.event.record + ("updated_at" to now)),
            recentlyPushedAt = { key -> if (key == "6101") now else null }
        )
        assertEquals(RealtimeApplyOutcome.IGNORED_ECHO, echoOutcome)
        assertNull(fakeDao.getEmployeeById("6101"))

        // 2. Pending local edit protects local unsynced changes
        fakeDao.upsertPendingEmployeeSync(PendingEmployeeSyncEntity("6101", EmployeeSyncAction.UPSERT))
        val pendingOutcome = engine.applyRealtimeEvent(insertFrame.event)
        assertEquals(RealtimeApplyOutcome.IGNORED_PENDING_LOCAL, pendingOutcome)
        fakeDao.deletePendingEmployeeSync("6101")

        // 3. Clean remote insert applies immediately to Room
        val insertOutcome = engine.applyRealtimeEvent(insertFrame.event)
        assertEquals(RealtimeApplyOutcome.APPLIED_UPSERT, insertOutcome)
        val saved = fakeDao.getEmployeeById("6101")
        assertNotNull(saved)
        assertEquals("QC", saved?.department)

        // 4. Remote delete removes local cache entry
        val deleteOutcome = engine.applyRealtimeEvent(
            PostgresChangeEvent(
                table = "employees",
                operation = RealtimeOperation.DELETE,
                oldRecord = mapOf("employee_id" to "6101")
            )
        )
        assertEquals(RealtimeApplyOutcome.APPLIED_DELETE, deleteOutcome)
        assertNull(fakeDao.getEmployeeById("6101"))

        // 5. Status history / employee_photos trigger full sync reconciliation
        assertEquals(
            RealtimeApplyOutcome.NEEDS_FULL_SYNC,
            engine.applyRealtimeEvent(
                PostgresChangeEvent(table = "status_history", operation = RealtimeOperation.INSERT)
            )
        )
    }

    private class FakeSupabaseEmployeeTransport : SupabaseEmployeeTransport {
        val remoteEmployees = linkedMapOf<String, SupabaseEmployeeRecord>()
        val remoteHistory = mutableListOf<SupabaseHistoryRecord>()
        val remotePhotoRefs = linkedMapOf<String, RemotePhotoRecord>()
        val remoteSectionProfiles = linkedMapOf<String, SupabaseSectionProfileRecord>()
        val bucketPhotos = mutableListOf<RemotePhotoRecord>()

        var employeesTableExists = true
        var employeesTableHttpCode = 200
        var employeePhotosTableExists = true
        var statusHistoryTableExists = true
        var sectionProfilesTableExists = true
        val dropOnUpsertIds = mutableSetOf<String>()

        override fun isConfigured(): Boolean = true

        override fun inspectDatabaseHealth(): Result<SupabaseDatabaseHealth> = Result.success(
            SupabaseDatabaseHealth(
                isConfigured = true,
                baseUrl = "https://supabase.test",
                targetBucket = "employee-photos",
                configuredBucketRaw = "employee-photos",
                bucketMismatchDetected = false,
                employeesTable = SupabaseTableProbe(
                    tableName = "employees",
                    exists = employeesTableExists,
                    rowCountSampled = remoteEmployees.size,
                    httpCode = if (employeesTableExists) 200 else employeesTableHttpCode.takeIf { it != 200 } ?: 404
                ),
                employeePhotosTable = SupabaseTableProbe("employee_photos", employeePhotosTableExists, remotePhotoRefs.size, if (employeePhotosTableExists) 200 else 404),
                statusHistoryTable = SupabaseTableProbe("status_history", statusHistoryTableExists, remoteHistory.size, if (statusHistoryTableExists) 200 else 404),
                storageObjectsFound = bucketPhotos.size
            )
        )

        override fun fetchAllEmployees(): Result<List<SupabaseEmployeeRecord>> =
            Result.success(remoteEmployees.values.toList())

        override fun upsertEmployees(records: List<SupabaseEmployeeRecord>): Result<Unit> {
            records.filterNot { it.employeeId in dropOnUpsertIds }
                .forEach { remoteEmployees[it.employeeId] = it }
            return Result.success(Unit)
        }

        override fun deleteEmployee(employeeId: String): Result<Unit> {
            remoteEmployees.remove(employeeId)
            remotePhotoRefs.remove(employeeId)
            remoteHistory.removeAll { it.employeeId.equals(employeeId, ignoreCase = true) }
            return Result.success(Unit)
        }

        override fun fetchAllStatusHistory(): Result<List<SupabaseHistoryRecord>> =
            Result.success(remoteHistory.toList())

        override fun upsertStatusHistory(records: List<SupabaseHistoryRecord>): Result<Unit> {
            val existingKeys = remoteHistory.map { "${it.employeeId.lowercase()}|${it.changedAt}|${it.newStatus.name}" }.toMutableSet()
            records.forEach { r ->
                val k = "${r.employeeId.lowercase()}|${r.changedAt}|${r.newStatus.name}"
                if (existingKeys.add(k)) remoteHistory.add(r)
            }
            return Result.success(Unit)
        }

        override fun upsertPhotoReferencesBatch(records: List<RemotePhotoRecord>): Result<Unit> {
            records.forEach { remotePhotoRefs[it.employeeId] = it }
            return Result.success(Unit)
        }

        override fun listBucketPhotos(): Result<List<RemotePhotoRecord>> =
            Result.success(bucketPhotos.toList())

        override fun fetchSectionProfiles(): Result<List<SupabaseSectionProfileRecord>> =
            if (sectionProfilesTableExists) {
                Result.success(remoteSectionProfiles.values.toList())
            } else {
                Result.failure(IllegalStateException("PGRST205_SECTION_PROFILES"))
            }

        override fun upsertSectionProfiles(records: List<SupabaseSectionProfileRecord>): Result<Unit> {
            if (!sectionProfilesTableExists) {
                return Result.failure(IllegalStateException("PGRST205_SECTION_PROFILES"))
            }
            records.forEach { remoteSectionProfiles[it.slotKey] = it }
            return Result.success(Unit)
        }
    }

    private class FakePhotoRefTransport : SupabasePhotoTransport {
        val refs = mutableListOf<RemotePhotoRecord>()
        override fun isConfigured(): Boolean = true
        override fun checkStorageObjectExists(objectPath: String) = Result.success(false)
        override fun uploadPhoto(objectPath: String, jpegBytes: ByteArray) = Result.success("")
        override fun upsertPhotoReference(record: RemotePhotoRecord) = Result.success(Unit)
        override fun deletePhotoReference(employeeId: String, storagePath: String?) = Result.success(Unit)
        override fun fetchRemotePhotoReferences() = Result.success(refs.toList())
        override fun downloadPhotoBytes(storagePath: String?, photoUrl: String?) = Result.failure<ByteArray>(Exception("unused"))
    }

    private class InMemorySyncDao : EmployeeDao {
        private val employees = MutableStateFlow<List<EmployeeEntity>>(emptyList())
        private val history = MutableStateFlow<List<StatusHistoryEntity>>(emptyList())
        private val photoQueue = MutableStateFlow<List<PendingPhotoSyncEntity>>(emptyList())
        private val empQueue = MutableStateFlow<List<PendingEmployeeSyncEntity>>(emptyList())
        private val sectionProfiles = MutableStateFlow<List<SectionProfileEntity>>(emptyList())

        override fun getAllEmployees(): Flow<List<EmployeeEntity>> = employees
        override fun observeEmployeeById(employeeId: String): Flow<EmployeeEntity?> =
            employees.map { list -> list.firstOrNull { it.employeeId == employeeId } }

        override suspend fun getEmployeeById(employeeId: String): EmployeeEntity? =
            employees.value.firstOrNull { it.employeeId == employeeId }

        override suspend fun getEmployeeByIdIgnoreCase(employeeId: String): EmployeeEntity? =
            employees.value.firstOrNull { it.employeeId.equals(employeeId, ignoreCase = true) }

        override suspend fun countByEmployeeId(employeeId: String): Int =
            employees.value.count { it.employeeId.equals(employeeId, ignoreCase = true) }

        override suspend fun getAllEmployeesOnce(): List<EmployeeEntity> = employees.value

        override suspend fun insertEmployee(employee: EmployeeEntity) {
            employees.value = employees.value + employee
        }

        override suspend fun insertEmployeesAbort(employees: List<EmployeeEntity>) {
            this.employees.value = this.employees.value + employees
        }

        override suspend fun insertEmployeesIgnoreDuplicates(employees: List<EmployeeEntity>): List<Long> {
            val keys = this.employees.value.map { it.employeeId.lowercase(Locale.ROOT) }.toMutableSet()
            val added = mutableListOf<EmployeeEntity>()
            val out = mutableListOf<Long>()
            employees.forEachIndexed { idx, emp ->
                if (keys.add(emp.employeeId.lowercase(Locale.ROOT))) {
                    added.add(emp)
                    out.add(idx.toLong())
                } else out.add(-1L)
            }
            this.employees.value = this.employees.value + added
            return out
        }

        override suspend fun updateEmployee(employee: EmployeeEntity) {
            employees.value = employees.value.map { if (it.employeeId == employee.employeeId) employee else it }
        }

        override suspend fun updateEmployeePhotoMetadataOnly(
            employeeId: String,
            photoPath: String?,
            photoHash: String?,
            remotePhotoUrl: String?,
            photoSyncStatus: PhotoSyncStatus,
            photoUpdatedAt: Long,
            updatedAt: Long
        ) {
            employees.value = employees.value.map {
                if (it.employeeId == employeeId) {
                    it.copy(
                        photoPath = photoPath,
                        photoHash = photoHash,
                        remotePhotoUrl = remotePhotoUrl,
                        photoSyncStatus = photoSyncStatus,
                        photoUpdatedAt = photoUpdatedAt,
                        updatedAt = updatedAt
                    )
                } else it
            }
        }

        override suspend fun updateVerifiedRosterFieldsOnly(
            employeeId: String,
            fullName: String,
            designation: String,
            contactNumber: String,
            joiningDate: String,
            updatedAt: Long
        ) {
            employees.value = employees.value.map {
                if (it.employeeId == employeeId) {
                    it.copy(
                        fullName = fullName,
                        designation = designation,
                        contactNumber = contactNumber,
                        joiningDate = joiningDate,
                        updatedAt = updatedAt
                    )
                } else it
            }
        }

        override suspend fun deleteEmployeeById(employeeId: String) {
            employees.value = employees.value.filterNot { it.employeeId == employeeId }
        }

        override suspend fun deleteEmployeesLocalCacheOnly(employeeIds: List<String>) {
            val ids = employeeIds.toSet()
            employees.value = employees.value.filterNot { it.employeeId in ids }
            history.value = history.value.filterNot { it.employeeId in ids }
            photoQueue.value = photoQueue.value.filterNot { it.employeeId in ids }
        }

        override suspend fun deleteAllEmployees() {
            employees.value = emptyList()
        }

        override fun observeStatusHistory(employeeId: String): Flow<List<StatusHistoryEntity>> =
            history.map { list -> list.filter { it.employeeId.equals(employeeId, ignoreCase = true) } }

        override fun observeRecentStatusChanges(limit: Int): Flow<List<StatusHistoryEntity>> =
            history.map { it.sortedByDescending { e -> e.changedAt }.take(limit) }

        override suspend fun getAllStatusHistoryOnce(): List<StatusHistoryEntity> = history.value

        override suspend fun insertStatusHistory(entry: StatusHistoryEntity) {
            history.value = history.value + entry
        }

        override suspend fun insertStatusHistoryBatch(entries: List<StatusHistoryEntity>) {
            history.value = history.value + entries
        }

        override suspend fun deleteStatusHistoryForEmployee(employeeId: String) {
            history.value = history.value.filterNot { it.employeeId.equals(employeeId, ignoreCase = true) }
        }

        override suspend fun deleteAllStatusHistory() {
            history.value = emptyList()
        }

        override fun observePendingPhotoSyncs(): Flow<List<PendingPhotoSyncEntity>> = photoQueue
        override suspend fun getPendingPhotoSyncsOnce(): List<PendingPhotoSyncEntity> = photoQueue.value
        override suspend fun getPendingPhotoSync(employeeId: String): PendingPhotoSyncEntity? =
            photoQueue.value.firstOrNull { it.employeeId == employeeId }

        override suspend fun upsertPendingPhotoSync(item: PendingPhotoSyncEntity) {
            photoQueue.value = photoQueue.value.filterNot { it.employeeId == item.employeeId } + item
        }

        override suspend fun upsertPendingPhotoSyncBatch(items: List<PendingPhotoSyncEntity>) {
            val keys = items.map { it.employeeId }.toSet()
            photoQueue.value = photoQueue.value.filterNot { it.employeeId in keys } + items
        }

        override suspend fun deletePendingPhotoSync(employeeId: String) {
            photoQueue.value = photoQueue.value.filterNot { it.employeeId == employeeId }
        }

        override suspend fun deleteAllPendingPhotoSyncs() {
            photoQueue.value = emptyList()
        }

        override suspend fun renamePendingSyncEmployeeId(oldId: String, newId: String) {
            photoQueue.value = photoQueue.value.map { if (it.employeeId == oldId) it.copy(employeeId = newId) else it }
        }

        override fun observePendingEmployeeSyncs(): Flow<List<PendingEmployeeSyncEntity>> = empQueue
        override suspend fun getPendingEmployeeSyncsOnce(): List<PendingEmployeeSyncEntity> = empQueue.value

        override suspend fun upsertPendingEmployeeSync(item: PendingEmployeeSyncEntity) {
            empQueue.value = empQueue.value.filterNot { it.employeeId == item.employeeId } + item
        }

        override suspend fun upsertPendingEmployeeSyncBatch(items: List<PendingEmployeeSyncEntity>) {
            val keys = items.map { it.employeeId }.toSet()
            empQueue.value = empQueue.value.filterNot { it.employeeId in keys } + items
        }

        override suspend fun deletePendingEmployeeSync(employeeId: String) {
            empQueue.value = empQueue.value.filterNot { it.employeeId == employeeId }
        }

        override suspend fun deleteAllPendingEmployeeSyncs() {
            empQueue.value = emptyList()
        }

        override suspend fun upsertEmployeesReplace(employees: List<EmployeeEntity>) {
            val keys = employees.map { it.employeeId }.toSet()
            this.employees.value = this.employees.value.filterNot { it.employeeId in keys } + employees
        }

        override suspend fun renameEmployeePrimaryKey(oldId: String, newId: String) {
            employees.value = employees.value.map { if (it.employeeId == oldId) it.copy(employeeId = newId) else it }
        }

        override suspend fun renameStatusHistoryEmployeeId(oldId: String, newId: String) {
            history.value = history.value.map {
                if (it.employeeId.equals(oldId, ignoreCase = true)) it.copy(employeeId = newId) else it
            }
        }

        override fun observeSectionProfiles(): Flow<List<SectionProfileEntity>> =
            sectionProfiles.map { it.sortedBy { p -> p.displayOrder } }

        override suspend fun getSectionProfilesOnce(): List<SectionProfileEntity> =
            sectionProfiles.value.sortedBy { it.displayOrder }

        override suspend fun getSectionProfile(slotKey: String): SectionProfileEntity? =
            sectionProfiles.value.firstOrNull { it.slotKey == slotKey }

        override suspend fun upsertSectionProfile(profile: SectionProfileEntity) {
            sectionProfiles.value = (sectionProfiles.value.filterNot { it.slotKey == profile.slotKey } + profile)
                .sortedBy { it.displayOrder }
        }

        override suspend fun upsertSectionProfilesBatch(profiles: List<SectionProfileEntity>) {
            val keys = profiles.map { it.slotKey }.toSet()
            sectionProfiles.value = (sectionProfiles.value.filterNot { it.slotKey in keys } + profiles)
                .sortedBy { it.displayOrder }
        }

        override suspend fun insertSectionProfilesIgnore(profiles: List<SectionProfileEntity>) {
            val existingKeys = sectionProfiles.value.map { it.slotKey }.toSet()
            val added = profiles.filterNot { it.slotKey in existingKeys }
            if (added.isNotEmpty()) {
                sectionProfiles.value = (sectionProfiles.value + added).sortedBy { it.displayOrder }
            }
        }
    }
}
