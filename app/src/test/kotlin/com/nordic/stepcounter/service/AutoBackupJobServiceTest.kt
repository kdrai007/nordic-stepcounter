package com.nordic.stepcounter.service

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nordic.stepcounter.data.backup.SafTreeBackupIO
import com.nordic.stepcounter.data.local.StepDatabase
import com.nordic.stepcounter.data.preferences.ProfilePreferences
import com.nordic.stepcounter.data.repository.StepRepository
import com.nordic.stepcounter.domain.backup.BackupCrypto
import com.nordic.stepcounter.domain.backup.EnvelopeInspection
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AutoBackupJobServiceTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var database: StepDatabase
    private lateinit var repository: StepRepository
    private val treeUri: Uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ABackups")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, StepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dataStore = PreferenceDataStoreFactory.create(
            scope = TestScope(UnconfinedTestDispatcher()),
            produceFile = { tempFolder.newFile("autobackup_prefs_${UUID.randomUUID()}.preferences_pb") }
        )
        val preferences = ProfilePreferences(dataStore)
        repository = StepRepository(database.stepDao(), preferences)
        StepRepository.setInstanceForTesting(repository)
        AutoBackupJobService.cancel(context)
    }

    @After
    fun tearDown() {
        AutoBackupJobService.cancel(context)
        database.close()
        StepRepository.resetInstance()
    }

    @Test
    fun scheduleAndCancel_persistUriAndManageOfflineJob() {
        val scheduled = AutoBackupJobService.schedule(context, treeUri)
        assertTrue(scheduled)
        assertTrue(AutoBackupJobService.isEnabled(context))
        assertEquals(treeUri, AutoBackupJobService.getPersistedTreeUri(context))

        val scheduler = context.getSystemService(JobScheduler::class.java)
        val job = scheduler.getPendingJob(AutoBackupJobService.JOB_ID)
        assertNotNull(job)
        assertEquals(JobInfo.NETWORK_TYPE_NONE, job!!.networkType)
        assertTrue(job.isPersisted)
        assertTrue(job.isPeriodic)

        AutoBackupJobService.cancel(context)
        assertFalse(AutoBackupJobService.isEnabled(context))
        assertNull(AutoBackupJobService.getPersistedTreeUri(context))
        assertNull(scheduler.getPendingJob(AutoBackupJobService.JOB_ID))
    }

    @Test
    fun performBackup_skipsWhenWritePermissionMissing() = runTest {
        val backupIO = mockk<SafTreeBackupIO>(relaxed = true)
        every { backupIO.hasPersistedWritePermission(treeUri) } returns false

        val result = AutoBackupJobService.performBackup(context, treeUri, backupIO, repository)
        assertTrue(result.isSuccess)
        coVerify(exactly = 0) { backupIO.writeAutoBackup(any(), any(), any()) }
        assertEquals(0L, repository.lastBackupTimestampFlow.first())
    }

    @Test
    fun performBackup_writesValidEnvelopeAndMarksCompleted() = runTest {
        val backupIO = mockk<SafTreeBackupIO>()
        val bytesSlot = slot<ByteArray>()
        every { backupIO.hasPersistedWritePermission(treeUri) } returns true
        coEvery {
            backupIO.writeAutoBackup(treeUri, capture(bytesSlot), SafTreeBackupIO.AUTO_BACKUP_FILENAME)
        } returns Result.success(Uri.parse("content://example/file.json"))

        repository.processHardwareSensorReading(rawSensorSteps = 1_234L, date = "2026-11-10", hour = 9)

        val result = AutoBackupJobService.performBackup(context, treeUri, backupIO, repository)
        assertTrue(result.isSuccess)
        assertTrue(repository.lastBackupTimestampFlow.first() > 0L)

        val inspection = BackupCrypto.inspectEnvelope(bytesSlot.captured)
        assertTrue(inspection is EnvelopeInspection.PlainPayload)
    }

    @Test
    fun resolveBackupTreeUri_prefersProfileUriFallsBackToPersistedAndSkipsWhenDisabled() = runTest {
        val profileUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ANordicBackups")

        // Enabled in profile with explicit URI -> uses profile URI even if SharedPreferences has a different one
        AutoBackupJobService.schedule(context, treeUri)
        repository.updateAutoBackupConfig(enabled = true, treeUri = profileUri.toString())
        assertEquals(profileUri, AutoBackupJobService.resolveBackupTreeUri(context, repository))

        // Enabled in profile with blank URI -> falls back to persisted SharedPreferences URI
        repository.updateAutoBackupConfig(enabled = true, treeUri = "")
        assertEquals(treeUri, AutoBackupJobService.resolveBackupTreeUri(context, repository))

        // Disabled in profile -> skips cleanly even if SharedPreferences still has a URI
        repository.updateAutoBackupConfig(enabled = false, treeUri = profileUri.toString())
        assertNull(AutoBackupJobService.resolveBackupTreeUri(context, repository))
    }

    @Test
    fun onStartJob_syncsWithProfilePreferences() = runTest {
        val profileUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ANordicBackups")
        val backupIO = mockk<SafTreeBackupIO>(relaxed = true)
        every { backupIO.hasPersistedWritePermission(profileUri) } returns true
        coEvery {
            backupIO.writeAutoBackup(profileUri, any(), SafTreeBackupIO.AUTO_BACKUP_FILENAME)
        } returns Result.success(Uri.parse("content://example/auto.json"))

        val controller = Robolectric.buildService(AutoBackupJobService::class.java)
        controller.create()
        val service = controller.get()
        service.backupIoFactory = { backupIO }

        // Disabled in profile -> skips cleanly without invoking writeAutoBackup
        AutoBackupJobService.schedule(context, treeUri)
        repository.updateAutoBackupConfig(enabled = false, treeUri = "")
        assertTrue(service.onStartJob(null))
        service.activeJob?.join()
        coVerify(exactly = 0) { backupIO.writeAutoBackup(any(), any(), any()) }

        // Enabled in profile -> writes to profile's configured treeUri
        repository.updateAutoBackupConfig(enabled = true, treeUri = profileUri.toString())
        assertTrue(service.onStartJob(null))
        service.activeJob?.join()
        coVerify(exactly = 1) { backupIO.writeAutoBackup(profileUri, any(), SafTreeBackupIO.AUTO_BACKUP_FILENAME) }

        controller.destroy()
    }
}
