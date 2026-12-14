package com.example

import com.example.data.local.EmployeeDao
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.PendingEmployeeSyncEntity
import com.example.data.model.PendingPhotoSyncEntity
import com.example.data.model.PhotoSyncAction
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.SectionProfileEntity
import com.example.data.model.StatusHistoryEntity
import com.example.data.remote.RemotePhotoRecord
import com.example.data.remote.SupabasePhotoTransport
import com.example.data.repository.PhotoSyncEngine
import com.example.data.repository.ProcessedPhotoResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Locale

class PhotoSyncLogicTest {

    private lateinit var tempDir: File
    private lateinit var fakeDao: InMemoryEmployeeDao
    private lateinit var fakeSupabase: FakeSupabasePhotoTransport
    private var isDeviceOnline: Boolean = false

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("sab_photo_sync_test").toFile()
        fakeDao = InMemoryEmployeeDao()
        fakeSupabase = FakeSupabasePhotoTransport()
        isDeviceOnline = false
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun createEngine(canWriteToCloud: () -> Boolean = { true }): PhotoSyncEngine {
        return PhotoSyncEngine(
            employeeDao = fakeDao,
            supabase = fakeSupabase,
            photoDirProvider = { tempDir },
            isOnline = { isDeviceOnline },
            canWriteToCloud = canWriteToCloud,
            saveDownloadedPhoto = { empId, bytes, dir ->
                val outFile = File(dir, "emp_${empId}_recovered.jpg").apply {
                    writeBytes(bytes)
                }
                ProcessedPhotoResult(
                    file = outFile,
                    sha256Hex = fakeHashFor(bytes),
                    width = 400,
                    height = 400,
                    byteSize = outFile.length()
                )
            }
        )
    }

    private fun fakeHashFor(bytes: ByteArray): String {
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return hex.padEnd(64, '0').take(64)
    }

    @Test
    fun offlineImportQueuesAndAutoSyncsWhenOnlineWithoutModifyingEmployeeDetails() = runBlocking {
        val originalEmp = EmployeeEntity(
            employeeId = "237",
            fullName = "Anower Hossain",
            designation = "Tech Leader",
            department = "Electroplating",
            joiningDate = "2020-01-15",
            contactNumber = "01700000001",
            remarks = "Senior shift supervisor",
            status = EmploymentStatus.ACTIVE
        )
        fakeDao.insertEmployee(originalEmp)

        val localPhoto = File(tempDir, "emp_237_local.jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val hash = "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2"
        val objectPath = "employees/237/$hash.jpg"

        fakeDao.applyPhotoMetadataAndEnqueueSync(
            employeeId = "237",
            photoPath = localPhoto.absolutePath,
            photoHash = hash,
            remotePhotoUrl = null,
            photoSyncStatus = PhotoSyncStatus.PENDING_UPLOAD,
            photoUpdatedAt = 1000L,
            updatedAt = 1000L,
            pendingPhotoSync = PendingPhotoSyncEntity(
                employeeId = "237",
                localFilePath = localPhoto.absolutePath,
                photoHash = hash,
                storageObjectPath = objectPath,
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = 1000L
            )
        )

        val engine = createEngine()

        // Step 1: Offline sync stays queued
        isDeviceOnline = false
        val offlineSummary = engine.syncPendingPhotos()
        assertTrue(offlineSummary.skippedOffline)
        assertEquals(1, offlineSummary.pendingRemaining)
        assertEquals(0, fakeSupabase.uploadCalls)

        // Step 2: Back online -> uploads cleanly & dequeues
        isDeviceOnline = true
        val onlineSummary = engine.syncPendingPhotos()
        assertEquals(1, onlineSummary.uploadedCount)
        assertEquals(0, onlineSummary.pendingRemaining)
        assertEquals(1, fakeSupabase.uploadCalls)
        assertEquals(1, fakeSupabase.upsertCalls)
        assertNull(fakeDao.getPendingPhotoSync("237"))

        // Verify employee info was NOT touched while photo fields updated
        val updatedEmp = fakeDao.getEmployeeById("237")!!
        assertEquals("Anower Hossain", updatedEmp.fullName)
        assertEquals("Tech Leader", updatedEmp.designation)
        assertEquals("Electroplating", updatedEmp.department)
        assertEquals("2020-01-15", updatedEmp.joiningDate)
        assertEquals("01700000001", updatedEmp.contactNumber)
        assertEquals("Senior shift supervisor", updatedEmp.remarks)
        assertEquals(EmploymentStatus.ACTIVE, updatedEmp.status)
        assertEquals(PhotoSyncStatus.SYNCED, updatedEmp.photoSyncStatus)
        assertNotNull(updatedEmp.remotePhotoUrl)
    }

    @Test
    fun preventsDuplicateUploadWhenObjectAlreadyExistsInSupabaseStorage() = runBlocking {
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "381",
                fullName = "Md.Jahid Hossen",
                designation = "Sr.Leader",
                status = EmploymentStatus.ACTIVE
            )
        )
        val localFile = File(tempDir, "emp_381.jpg").apply { writeBytes(byteArrayOf(9, 8, 7)) }
        val hash = "deadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeef"
        val storagePath = "employees/381/$hash.jpg"

        // Pre-seed cloud object existence
        fakeSupabase.storageObjects[storagePath] = byteArrayOf(9, 8, 7)

        fakeDao.applyPhotoMetadataAndEnqueueSync(
            employeeId = "381",
            photoPath = localFile.absolutePath,
            photoHash = hash,
            remotePhotoUrl = null,
            photoSyncStatus = PhotoSyncStatus.PENDING_UPLOAD,
            photoUpdatedAt = 2000L,
            updatedAt = 2000L,
            pendingPhotoSync = PendingPhotoSyncEntity(
                employeeId = "381",
                localFilePath = localFile.absolutePath,
                photoHash = hash,
                storageObjectPath = storagePath,
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = 2000L
            )
        )

        isDeviceOnline = true
        val summary = createEngine().syncPendingPhotos()

        assertEquals(0, summary.uploadedCount)
        assertEquals(1, summary.deduplicatedCount)
        assertEquals(0, fakeSupabase.uploadCalls)
        assertEquals(PhotoSyncStatus.SYNCED, fakeDao.getEmployeeById("381")?.photoSyncStatus)
    }

    @Test
    fun failedUploadRetriesCleanlyOnNextSync() = runBlocking {
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "468",
                fullName = "Md. Parvez",
                designation = "Junior Operator",
                status = EmploymentStatus.ACTIVE
            )
        )
        val localFile = File(tempDir, "emp_468.jpg").apply { writeBytes(byteArrayOf(5, 4, 3)) }
        val hash = "1111222233334444555566667777888899990000aaaabbbbccccddddeeeeffff"

        fakeDao.applyPhotoMetadataAndEnqueueSync(
            employeeId = "468",
            photoPath = localFile.absolutePath,
            photoHash = hash,
            remotePhotoUrl = null,
            photoSyncStatus = PhotoSyncStatus.PENDING_UPLOAD,
            photoUpdatedAt = 3000L,
            updatedAt = 3000L,
            pendingPhotoSync = PendingPhotoSyncEntity(
                employeeId = "468",
                localFilePath = localFile.absolutePath,
                photoHash = hash,
                storageObjectPath = "employees/468/$hash.jpg",
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = 3000L
            )
        )

        isDeviceOnline = true
        fakeSupabase.failNextUpload = true
        val engine = createEngine()

        val firstAttempt = engine.syncPendingPhotos()
        assertEquals(1, firstAttempt.failedCount)
        assertEquals(1, firstAttempt.pendingRemaining)
        assertEquals(PhotoSyncStatus.FAILED, fakeDao.getEmployeeById("468")?.photoSyncStatus)
        assertEquals(1, fakeDao.getPendingPhotoSync("468")?.attemptCount)

        // Second attempt succeeds
        fakeSupabase.failNextUpload = false
        val retryAttempt = engine.syncPendingPhotos()
        assertEquals(0, retryAttempt.failedCount)
        assertEquals(1, retryAttempt.uploadedCount)
        assertEquals(0, retryAttempt.pendingRemaining)
        assertEquals(PhotoSyncStatus.SYNCED, fakeDao.getEmployeeById("468")?.photoSyncStatus)
    }

    @Test
    fun cancellationDuringPhotoUploadPropagatesAndKeepsPendingQueue() = runBlocking {
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "702",
                fullName = "Test Employee",
                designation = "Operator",
                status = EmploymentStatus.ACTIVE
            )
        )
        val localFile = File(tempDir, "emp_702.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val hash = fakeHashFor(byteArrayOf(1, 2, 3))
        fakeDao.applyPhotoMetadataAndEnqueueSync(
            employeeId = "702",
            photoPath = localFile.absolutePath,
            photoHash = hash,
            remotePhotoUrl = null,
            photoSyncStatus = PhotoSyncStatus.PENDING_UPLOAD,
            photoUpdatedAt = 7000L,
            updatedAt = 7000L,
            pendingPhotoSync = PendingPhotoSyncEntity(
                employeeId = "702",
                localFilePath = localFile.absolutePath,
                photoHash = hash,
                storageObjectPath = "employees/702/$hash.jpg",
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = 7000L
            )
        )

        isDeviceOnline = true
        fakeSupabase.cancelNextUpload = true
        var cancellationPropagated = false
        try {
            createEngine().syncPendingPhotos()
        } catch (_: CancellationException) {
            cancellationPropagated = true
        }

        assertTrue(cancellationPropagated)
        assertNotNull(fakeDao.getPendingPhotoSync("702"))
        assertEquals(PhotoSyncStatus.PENDING_UPLOAD, fakeDao.getEmployeeById("702")?.photoSyncStatus)
        assertEquals(0, fakeSupabase.upsertCalls)
    }

    @Test
    fun reinstallRecoveryDownloadsMissingPhotosAndSkipsUnchangedOrPendingLocalOnes() = runBlocking {
        val bytesA = byteArrayOf(10, 20, 30)
        val hashA = fakeHashFor(bytesA)
        val existingFileA = File(tempDir, "emp_237_existing.jpg").apply { writeBytes(bytesA) }

        val bytesB = byteArrayOf(40, 50, 60)
        val hashB = fakeHashFor(bytesB)

        val bytesC = byteArrayOf(70, 80, 90)
        val hashC = fakeHashFor(bytesC)
        val pendingFileC = File(tempDir, "emp_468_pending.jpg").apply { writeBytes(byteArrayOf(99, 99)) }

        // 237 already has up-to-date local file with matching hash -> should NOT download
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "237",
                fullName = "Anower Hossain",
                designation = "Tech Leader",
                photoPath = existingFileA.absolutePath,
                photoHash = hashA,
                remotePhotoUrl = "https://supabase.test/employees/237/$hashA.jpg",
                photoSyncStatus = PhotoSyncStatus.SYNCED,
                status = EmploymentStatus.ACTIVE
            )
        )
        // 381 lost local photo after reinstall -> should download
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "381",
                fullName = "Md.Jahid Hossen",
                designation = "Sr.Leader",
                photoPath = null,
                photoHash = null,
                status = EmploymentStatus.ACTIVE
            )
        )
        // 468 has newer offline pending local upload -> must NOT be overwritten by older cloud version
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "468",
                fullName = "Md. Parvez",
                designation = "Junior Operator",
                photoPath = pendingFileC.absolutePath,
                photoHash = "local_pending_hash",
                photoSyncStatus = PhotoSyncStatus.PENDING_UPLOAD,
                status = EmploymentStatus.ACTIVE
            )
        )
        fakeDao.upsertPendingPhotoSync(
            PendingPhotoSyncEntity(
                employeeId = "468",
                localFilePath = pendingFileC.absolutePath,
                photoHash = "local_pending_hash",
                storageObjectPath = "employees/468/local_pending_hash.jpg",
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = 5000L
            )
        )

        fakeSupabase.storageObjects["employees/237/$hashA.jpg"] = bytesA
        fakeSupabase.storageObjects["employees/381/$hashB.jpg"] = bytesB
        fakeSupabase.storageObjects["employees/468/$hashC.jpg"] = bytesC

        fakeSupabase.remoteTable["237"] = RemotePhotoRecord(
            employeeId = "237",
            photoUrl = "https://supabase.test/employees/237/$hashA.jpg",
            storagePath = "employees/237/$hashA.jpg",
            photoHash = hashA,
            updatedAt = 100L
        )
        fakeSupabase.remoteTable["381"] = RemotePhotoRecord(
            employeeId = "381",
            photoUrl = "https://supabase.test/employees/381/$hashB.jpg",
            storagePath = "employees/381/$hashB.jpg",
            photoHash = hashB,
            updatedAt = 200L
        )
        fakeSupabase.remoteTable["468"] = RemotePhotoRecord(
            employeeId = "468",
            photoUrl = "https://supabase.test/employees/468/$hashC.jpg",
            storagePath = "employees/468/$hashC.jpg",
            photoHash = hashC,
            updatedAt = 150L
        )

        isDeviceOnline = true
        val summary = createEngine().recoverPhotosFromSupabase()

        assertEquals(1, summary.downloadedCount)
        assertEquals(1, summary.skippedUnchangedCount)
        assertEquals(1, summary.skippedPendingLocalCount)
        assertEquals(1, fakeSupabase.downloadCalls)

        val recovered381 = fakeDao.getEmployeeById("381")!!
        assertEquals("Md.Jahid Hossen", recovered381.fullName)
        assertEquals("Sr.Leader", recovered381.designation)
        assertNotNull(recovered381.photoPath)
        assertTrue(File(recovered381.photoPath!!).exists())
        assertEquals(PhotoSyncStatus.SYNCED, recovered381.photoSyncStatus)

        // Pending 468 stays untouched
        assertEquals("local_pending_hash", fakeDao.getEmployeeById("468")?.photoHash)
    }

    @Test
    fun autoEnqueuesLocalPhotosMissingRemoteUrlDuringSync() = runBlocking {
        val localFile = File(tempDir, "emp_501_local.jpg").apply {
            writeBytes(byteArrayOf(21, 22, 23, 24))
        }
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "501",
                fullName = "Rafiqul Islam",
                designation = "Operator",
                photoPath = localFile.absolutePath,
                photoHash = null,
                remotePhotoUrl = null,
                photoSyncStatus = PhotoSyncStatus.NONE,
                status = EmploymentStatus.ACTIVE
            )
        )

        isDeviceOnline = true
        val summary = createEngine().syncPendingPhotos()

        assertEquals(1, summary.uploadedCount)
        assertEquals(0, summary.failedCount)
        val emp = fakeDao.getEmployeeById("501")!!
        assertEquals(PhotoSyncStatus.SYNCED, emp.photoSyncStatus)
        assertNotNull(emp.remotePhotoUrl)
    }

    @Test
    fun missingLocalPhotoKeepsQueueAndReportsFailureInsteadOfSilentlyDroppingIt() = runBlocking {
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "650",
                fullName = "Missing Source Photo",
                designation = "Operator",
                photoPath = File(tempDir, "does_not_exist.jpg").absolutePath,
                photoHash = "missing_hash_650",
                photoSyncStatus = PhotoSyncStatus.PENDING_UPLOAD,
                status = EmploymentStatus.ACTIVE
            )
        )
        fakeDao.upsertPendingPhotoSync(
            PendingPhotoSyncEntity(
                employeeId = "650",
                localFilePath = File(tempDir, "does_not_exist.jpg").absolutePath,
                photoHash = "missing_hash_650",
                storageObjectPath = "employees/650/missing_hash_650.jpg",
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = 100L
            )
        )

        isDeviceOnline = true
        val summary = createEngine().syncPendingPhotos()

        assertEquals(1, summary.failedCount)
        assertEquals(1, summary.pendingRemaining)
        assertTrue(summary.failedItems.any { it.contains("650") && it.contains("missing") })
        assertEquals(1, fakeDao.getPendingPhotoSync("650")?.attemptCount)
        assertEquals(PhotoSyncStatus.FAILED, fakeDao.getEmployeeById("650")?.photoSyncStatus)
        assertEquals(0, fakeSupabase.uploadCalls)
    }

    @Test
    fun missingLocalCacheDoesNotInvalidateAlreadySyncedCloudPhoto() = runBlocking {
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "651",
                fullName = "Cloud Photo Exists",
                designation = "Operator",
                photoPath = File(tempDir, "missing_but_cloud_synced.jpg").absolutePath,
                photoHash = "cloud_hash_651",
                remotePhotoUrl = "https://supabase.test/employees/651/cloud_hash_651.jpg",
                photoSyncStatus = PhotoSyncStatus.SYNCED,
                status = EmploymentStatus.ACTIVE
            )
        )
        fakeDao.upsertPendingPhotoSync(
            PendingPhotoSyncEntity(
                employeeId = "651",
                localFilePath = File(tempDir, "missing_but_cloud_synced.jpg").absolutePath,
                photoHash = "cloud_hash_651",
                storageObjectPath = "employees/651/cloud_hash_651.jpg",
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = 100L
            )
        )

        isDeviceOnline = true
        val summary = createEngine().syncPendingPhotos()

        assertEquals(0, summary.failedCount)
        assertEquals(0, summary.pendingRemaining)
        assertEquals(1, summary.deduplicatedCount)
        assertEquals(PhotoSyncStatus.SYNCED, fakeDao.getEmployeeById("651")?.photoSyncStatus)
    }

    @Test
    fun readOnlyPhotoSyncSkipsUploadsWithoutErrorsWhilePermittingRecovery() = runBlocking {
        val localFile = File(tempDir, "emp_601_local.jpg").apply {
            writeBytes(byteArrayOf(31, 32, 33, 34))
        }
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "601",
                fullName = "Read Only Test",
                designation = "Operator",
                photoPath = localFile.absolutePath,
                photoHash = "local_hash_601",
                photoSyncStatus = PhotoSyncStatus.PENDING_UPLOAD,
                status = EmploymentStatus.ACTIVE
            )
        )
        fakeDao.upsertPendingPhotoSync(
            PendingPhotoSyncEntity(
                employeeId = "601",
                localFilePath = localFile.absolutePath,
                photoHash = "local_hash_601",
                storageObjectPath = "employees/601/local_hash_601.jpg",
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = 100L
            )
        )

        isDeviceOnline = true
        val summary = createEngine(canWriteToCloud = { false }).syncPendingPhotos()

        assertTrue(summary.skippedOwnerAuth)
        assertEquals(0, summary.uploadedCount)
        assertEquals(0, summary.failedCount)
        assertEquals(1, summary.pendingRemaining)
        assertEquals(0, fakeSupabase.uploadCalls)
    }

    @Test
    fun recoverMissingLocalPhotosFastDownloadsOnlyMissingOfflineFiles() = runBlocking {
        val cachedFile = File(tempDir, "emp_701.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "701",
                fullName = "Already Cached",
                designation = "Operator",
                photoPath = cachedFile.absolutePath,
                photoHash = "h701",
                remotePhotoUrl = "https://supabase.test/employees/701/h701.jpg",
                photoSyncStatus = PhotoSyncStatus.SYNCED,
                status = EmploymentStatus.ACTIVE
            )
        )
        fakeDao.insertEmployee(
            EmployeeEntity(
                employeeId = "702",
                fullName = "Missing Local File",
                designation = "Operator",
                photoPath = null,
                photoHash = "h702",
                remotePhotoUrl = "https://supabase.test/employees/702/h702.jpg",
                photoSyncStatus = PhotoSyncStatus.SYNCED,
                status = EmploymentStatus.ACTIVE
            )
        )
        fakeSupabase.storageObjects["employees/702/h702.jpg"] = byteArrayOf(10, 20, 30, 40)

        isDeviceOnline = true
        val summary = createEngine().recoverMissingLocalPhotosFast()

        assertEquals(1, summary.downloadedCount)
        assertEquals(0, summary.failedCount)
        assertEquals(1, fakeSupabase.downloadCalls)
        assertNotNull(fakeDao.getEmployeeById("702")?.photoPath)
    }

    private class FakeSupabasePhotoTransport : SupabasePhotoTransport {
        val storageObjects = mutableMapOf<String, ByteArray>()
        val remoteTable = mutableMapOf<String, RemotePhotoRecord>()
        var uploadCalls = 0
        var upsertCalls = 0
        var downloadCalls = 0
        var failNextUpload = false
        var cancelNextUpload = false

        override fun isConfigured(): Boolean = true

        override fun checkStorageObjectExists(objectPath: String): Result<Boolean> =
            Result.success(storageObjects.containsKey(objectPath))

        override fun uploadPhoto(objectPath: String, jpegBytes: ByteArray): Result<String> {
            uploadCalls++
            if (cancelNextUpload) {
                cancelNextUpload = false
                throw CancellationException("Simulated sync cancellation")
            }
            if (failNextUpload) return Result.failure(IllegalStateException("Simulated network error"))
            storageObjects[objectPath] = jpegBytes
            return Result.success("https://supabase.test/$objectPath")
        }

        override fun upsertPhotoReference(record: RemotePhotoRecord): Result<Unit> {
            upsertCalls++
            remoteTable[record.employeeId] = record
            return Result.success(Unit)
        }

        override fun deletePhotoReference(employeeId: String, storagePath: String?): Result<Unit> {
            if (!storagePath.isNullOrBlank()) storageObjects.remove(storagePath)
            remoteTable.remove(employeeId)
            return Result.success(Unit)
        }

        override fun fetchRemotePhotoReferences(): Result<List<RemotePhotoRecord>> =
            Result.success(remoteTable.values.toList())

        override fun downloadPhotoBytes(storagePath: String?, photoUrl: String?): Result<ByteArray> {
            downloadCalls++
            val bytes = storagePath?.let { storageObjects[it] }
                ?: return Result.failure(IllegalStateException("Object not found"))
            return Result.success(bytes)
        }
    }

    private class InMemoryEmployeeDao : EmployeeDao {
        private val employees = MutableStateFlow<List<EmployeeEntity>>(emptyList())
        private val history = MutableStateFlow<List<StatusHistoryEntity>>(emptyList())
        private val syncQueue = MutableStateFlow<List<PendingPhotoSyncEntity>>(emptyList())
        private val empSyncQueue = MutableStateFlow<List<PendingEmployeeSyncEntity>>(emptyList())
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
            val existingKeys = this.employees.value.map { it.employeeId.lowercase(Locale.ROOT) }.toMutableSet()
            val added = mutableListOf<EmployeeEntity>()
            val ids = mutableListOf<Long>()
            employees.forEachIndexed { idx, emp ->
                if (existingKeys.add(emp.employeeId.lowercase(Locale.ROOT))) {
                    added.add(emp)
                    ids.add(idx.toLong())
                } else {
                    ids.add(-1L)
                }
            }
            this.employees.value = this.employees.value + added
            return ids
        }

        override suspend fun updateEmployee(employee: EmployeeEntity) {
            employees.value = employees.value.map {
                if (it.employeeId == employee.employeeId) employee else it
            }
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
            syncQueue.value = syncQueue.value.filterNot { it.employeeId in ids }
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

        override fun observePendingPhotoSyncs(): Flow<List<PendingPhotoSyncEntity>> = syncQueue

        override suspend fun getPendingPhotoSyncsOnce(): List<PendingPhotoSyncEntity> = syncQueue.value

        override suspend fun getPendingPhotoSync(employeeId: String): PendingPhotoSyncEntity? =
            syncQueue.value.firstOrNull { it.employeeId == employeeId }

        override suspend fun upsertPendingPhotoSync(item: PendingPhotoSyncEntity) {
            syncQueue.value = syncQueue.value.filterNot { it.employeeId == item.employeeId } + item
        }

        override suspend fun upsertPendingPhotoSyncBatch(items: List<PendingPhotoSyncEntity>) {
            val keys = items.map { it.employeeId }.toSet()
            syncQueue.value = syncQueue.value.filterNot { it.employeeId in keys } + items
        }

        override suspend fun deletePendingPhotoSync(employeeId: String) {
            syncQueue.value = syncQueue.value.filterNot { it.employeeId == employeeId }
        }

        override suspend fun deleteAllPendingPhotoSyncs() {
            syncQueue.value = emptyList()
        }

        override suspend fun renamePendingSyncEmployeeId(oldId: String, newId: String) {
            syncQueue.value = syncQueue.value.map {
                if (it.employeeId == oldId) it.copy(employeeId = newId) else it
            }
        }

        override suspend fun renameEmployeePrimaryKey(oldId: String, newId: String) {
            employees.value = employees.value.map {
                if (it.employeeId == oldId) it.copy(employeeId = newId) else it
            }
        }

        override suspend fun renameStatusHistoryEmployeeId(oldId: String, newId: String) {
            history.value = history.value.map {
                if (it.employeeId.equals(oldId, ignoreCase = true)) it.copy(employeeId = newId) else it
            }
        }

        override fun observePendingEmployeeSyncs(): Flow<List<PendingEmployeeSyncEntity>> = empSyncQueue

        override suspend fun getPendingEmployeeSyncsOnce(): List<PendingEmployeeSyncEntity> = empSyncQueue.value

        override suspend fun upsertPendingEmployeeSync(item: PendingEmployeeSyncEntity) {
            empSyncQueue.value = empSyncQueue.value.filterNot { it.employeeId == item.employeeId } + item
        }

        override suspend fun upsertPendingEmployeeSyncBatch(items: List<PendingEmployeeSyncEntity>) {
            val keys = items.map { it.employeeId }.toSet()
            empSyncQueue.value = empSyncQueue.value.filterNot { it.employeeId in keys } + items
        }

        override suspend fun deletePendingEmployeeSync(employeeId: String) {
            empSyncQueue.value = empSyncQueue.value.filterNot { it.employeeId == employeeId }
        }

        override suspend fun deleteAllPendingEmployeeSyncs() {
            empSyncQueue.value = emptyList()
        }

        override suspend fun upsertEmployeesReplace(employees: List<EmployeeEntity>) {
            val keys = employees.map { it.employeeId }.toSet()
            this.employees.value = this.employees.value.filterNot { it.employeeId in keys } + employees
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
