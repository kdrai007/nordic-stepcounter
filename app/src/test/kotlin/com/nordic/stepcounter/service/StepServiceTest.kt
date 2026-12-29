package com.nordic.stepcounter.service

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nordic.stepcounter.R
import com.nordic.stepcounter.data.local.StepDatabase
import com.nordic.stepcounter.data.preferences.AppTheme
import com.nordic.stepcounter.data.preferences.ProfilePreferences
import com.nordic.stepcounter.data.preferences.ThemeAppearance
import com.nordic.stepcounter.data.preferences.ThemePalette
import com.nordic.stepcounter.data.preferences.UserProfile
import com.nordic.stepcounter.data.repository.StepRepository
import com.nordic.stepcounter.widget.StepCounterWidgetProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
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
import org.robolectric.Shadows.shadowOf
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StepServiceTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var application: Application
    private lateinit var database: StepDatabase
    private lateinit var preferences: ProfilePreferences
    private lateinit var repository: StepRepository
    private var stepSensor: android.hardware.Sensor? = null
    private var fakeBootCount = 10
    private var fakeCurrentDate = "2026-11-10"
    private var fakeNowMillis = ZonedDateTime.of(2026, 11, 10, 12, 0, 0, 0, ZoneOffset.UTC)
        .toInstant()
        .toEpochMilli()

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        val sensorManager = application.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
        val shadowSensorManager = shadowOf(sensorManager)
        val sensor = org.robolectric.shadows.ShadowSensor.newInstance(android.hardware.Sensor.TYPE_STEP_COUNTER)
        stepSensor = sensor
        shadowSensorManager.addSensor(sensor)

        database = Room.inMemoryDatabaseBuilder(application, StepDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dataStoreScope = TestScope(UnconfinedTestDispatcher())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { tempFolder.newFile("svc_prefs_${UUID.randomUUID()}.preferences_pb") }
        )
        preferences = ProfilePreferences(dataStore)
        repository = StepRepository(
            stepDao = database.stepDao(),
            preferences = preferences,
            bootCountProvider = { fakeBootCount },
            installationIdProvider = { "svc-test-device" },
            currentTimeMillisProvider = { fakeNowMillis },
            zoneIdProvider = { ZoneOffset.UTC }
        )
        StepRepository.setInstanceForTesting(repository)
    }

    @After
    fun tearDown() {
        shadowOf(Looper.getMainLooper()).idle()
        database.close()
        StepRepository.resetInstance()
    }

    @Test
    fun onCreate_stopsSelfIfActivityRecognitionPermissionNotGranted() {
        val shadowApp = shadowOf(application)
        shadowApp.denyPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        val service = controller.get()
        controller.create()

        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun onStartCommand_stopsSelfAndReturnsNotStickyIfPermissionMissing() {
        val shadowApp = shadowOf(application)
        shadowApp.denyPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()

        val startCommandResult = service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )

        assertEquals(Service.START_NOT_STICKY, startCommandResult)
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun onStartCommand_startsForegroundTrackingWhenPermissionGranted(): Unit = runBlocking {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()
        service.currentDateProvider = { fakeCurrentDate }

        val startCommandResult = service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )

        assertEquals(Service.START_STICKY, startCommandResult)
        assertFalse(shadowOf(service).isStoppedBySelf)

        val shadowService = shadowOf(service)
        val notification = shadowService.lastForegroundNotification
        assertNotNull(notification)
        assertEquals(StepCounterService.NOTIFICATION_ID, shadowService.lastForegroundNotificationId)

        val notificationManager = application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = notificationManager.getNotificationChannel(StepCounterService.CHANNEL_ID)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)

        withTimeout(5000) {
            while (repository.getDailyRecordDirect(fakeCurrentDate) == null) {
                delay(10)
            }
        }
        controller.destroy()
    }

    @Test
    fun actionPauseResumeAndTogglePause_serializeAccurately(): Unit = runBlocking {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()
        service.currentDateProvider = { fakeCurrentDate }

        // Establish initial reading so warm pause/resume does not flag pendingResumeBaseline
        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )
        service.enqueueSensorReadingForTest(StepSensorReading(1000L))
        withTimeout(5000) {
            while (repository.getSensorStateDirect()?.lastSensorStepValue != 1000L) {
                delay(10)
            }
        }

        // ACTION_PAUSE
        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_PAUSE
            },
            0,
            2
        )
        assertTrue(withTimeout(5000) { repository.isPausedFlow.first { it } })

        // ACTION_RESUME
        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_RESUME
            },
            0,
            3
        )
        assertFalse(withTimeout(5000) { repository.isPausedFlow.first { !it } })

        // ACTION_TOGGLE_PAUSE twice rapidly: true then false
        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_TOGGLE_PAUSE
            },
            0,
            4
        )
        assertTrue(withTimeout(5000) { repository.isPausedFlow.first { it } })

        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_TOGGLE_PAUSE
            },
            0,
            5
        )
        assertFalse(withTimeout(5000) { repository.isPausedFlow.first { !it } })

        controller.destroy()
    }

    @Test
    fun coldStartResume_whilePausedBeforeInitialSensorEvent_ignoresPausedSteps(): Unit = runBlocking {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        // Prior session paused at 1000 steps with 200 today steps
        repository.processHardwareSensorReading(1000L, fakeCurrentDate, 10)
        repository.processHardwareSensorReading(1200L, fakeCurrentDate, 10)
        repository.setPaused(true)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()
        service.currentDateProvider = { fakeCurrentDate }

        // User taps Resume immediately on cold start before initial sensor event arrives
        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_TOGGLE_PAUSE
            },
            0,
            1
        )
        assertFalse(withTimeout(5000) { repository.isPausedFlow.first { !it } })

        // Initial sensor event arrives milliseconds later with 800 paused transit steps (1200 -> 2000)
        service.enqueueSensorReadingForTest(StepSensorReading(2000L))
        withTimeout(5000) {
            while (repository.getSensorStateDirect()?.lastSensorStepValue != 2000L) {
                delay(10)
            }
        }
        assertEquals(200, repository.getDailyRecordDirect(fakeCurrentDate)?.steps)

        // Real steps taken after resuming DO count
        service.enqueueSensorReadingForTest(StepSensorReading(2045L))
        withTimeout(5000) {
            while (repository.getDailyRecordDirect(fakeCurrentDate)?.steps != 245) {
                delay(10)
            }
        }
        assertEquals(245, repository.getDailyRecordDirect(fakeCurrentDate)?.steps)

        controller.destroy()
    }

    @Test
    fun fifoActor_serializesConcurrentBurstsAndBlocksOutOfOrderPhantomSpike(): Unit = runBlocking {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()
        service.currentDateProvider = { fakeCurrentDate }
        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )

        // Rapid burst: 10000 baseline, +50, +65, +80, plus out-of-order regression 10070
        service.enqueueSensorReadingForTest(StepSensorReading(10000L))
        service.enqueueSensorReadingForTest(StepSensorReading(10050L))
        service.enqueueSensorReadingForTest(StepSensorReading(10065L))
        service.enqueueSensorReadingForTest(StepSensorReading(10080L))
        service.enqueueSensorReadingForTest(StepSensorReading(10070L))
        service.enqueueSensorReadingForTest(StepSensorReading(10090L))

        val finalState = withTimeout(5000) {
            while (repository.getSensorStateDirect()?.lastSensorStepValue != 10090L) {
                delay(10)
            }
            repository.getSensorStateDirect()
        }
        assertEquals(10090L, finalState?.lastSensorStepValue)
        assertEquals(90, repository.getDailyRecordDirect(fakeCurrentDate)?.steps)

        controller.destroy()
    }

    @Test
    fun actionStop_preventsGhostNotificationsFromLateUpdates(): Unit = runBlocking {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()
        service.currentDateProvider = { fakeCurrentDate }
        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )
        withTimeout(5000) {
            while (repository.getDailyRecordDirect(fakeCurrentDate) == null) {
                delay(10)
            }
        }

        val stopResult = service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_STOP
            },
            0,
            2
        )

        assertEquals(Service.START_NOT_STICKY, stopResult)
        assertTrue(shadowOf(service).isStoppedBySelf)

        val notificationManager = application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = shadowOf(notificationManager)
        notificationManager.cancelAll()

        // Attempt late notification update after STOP; must be ignored cleanly
        service.updateNotification(999, 6000, false)
        assertEquals(0, shadowNm.allNotifications.size)

        controller.destroy()
    }

    @Test
    fun dateChangedBroadcast_refreshesNotificationForNewDay(): Unit = runBlocking {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()
        service.currentDateProvider = { fakeCurrentDate }

        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )

        // Day 1 has 500 steps
        repository.processHardwareSensorReading(5000L, fakeCurrentDate, 20)
        repository.processHardwareSensorReading(5500L, fakeCurrentDate, 21)
        service.updateNotificationForCurrentState()

        // Roll over date and broadcast ACTION_DATE_CHANGED
        fakeCurrentDate = "2026-11-11"
        fakeNowMillis = ZonedDateTime.of(2026, 11, 11, 0, 1, 0, 0, ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        application.sendBroadcast(Intent(Intent.ACTION_DATE_CHANGED).setPackage(application.packageName))
        shadowOf(Looper.getMainLooper()).idle()

        val notificationManager = application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Wait until the Channel actor initializes the new day and refreshes the notification
        val title = withTimeout(5000) {
            var latestTitle = ""
            while (true) {
                val notif = shadowOf(notificationManager).getNotification(StepCounterService.NOTIFICATION_ID)
                latestTitle = notif?.extras?.getString(android.app.Notification.EXTRA_TITLE) ?: ""
                if (latestTitle.startsWith("0 ")) break
                delay(10)
            }
            latestTitle
        }
        assertTrue("Expected notification to refresh to 0 steps, got: '$title'", title.startsWith("0 "))

        controller.destroy()
    }

    @Test
    fun bootReceiver_startsServiceWhenPermissionGrantedOnBootCompleted() {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val receiver = BootReceiver()
        val intent = Intent(Intent.ACTION_BOOT_COMPLETED)
        receiver.onReceive(application, intent)

        val startedServiceIntent = shadowApp.nextStartedService
        assertNotNull(startedServiceIntent)
        assertEquals(StepCounterService::class.java.name, startedServiceIntent.component?.className)
        assertEquals(StepCounterService.ACTION_START, startedServiceIntent.action)
    }

    @Test
    fun bootReceiver_startsServiceWhenPermissionGrantedOnPackageReplaced() {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val receiver = BootReceiver()
        val intent = Intent(Intent.ACTION_MY_PACKAGE_REPLACED)
        receiver.onReceive(application, intent)

        val startedServiceIntent = shadowApp.nextStartedService
        assertNotNull(startedServiceIntent)
        assertEquals(StepCounterService::class.java.name, startedServiceIntent.component?.className)
        assertEquals(StepCounterService.ACTION_START, startedServiceIntent.action)
    }

    @Test
    fun onStartCommand_stopsCleanlyWhenSensorNotAvailable() {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        val sensorManager = application.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
        val shadowSensorManager = shadowOf(sensorManager)
        stepSensor?.let { shadowSensorManager.removeSensor(it) }

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()

        val startCommandResult = service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )

        assertEquals(Service.START_NOT_STICKY, startCommandResult)
        assertTrue(shadowOf(service).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun bootReceiver_doesNotStartServiceWhenSensorMissing() {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        val sensorManager = application.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
        val shadowSensorManager = shadowOf(sensorManager)
        stepSensor?.let { shadowSensorManager.removeSensor(it) }

        val receiver = BootReceiver()
        val intent = Intent(Intent.ACTION_BOOT_COMPLETED)
        receiver.onReceive(application, intent)

        val startedServiceIntent = shadowApp.nextStartedService
        assertNull(startedServiceIntent)
    }

    @Test
    fun bootReceiver_doesNotStartServiceWhenPermissionDenied() {
        val shadowApp = shadowOf(application)
        shadowApp.denyPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val receiver = BootReceiver()
        val intent = Intent(Intent.ACTION_BOOT_COMPLETED)
        receiver.onReceive(application, intent)

        val startedServiceIntent = shadowApp.nextStartedService
        assertNull(startedServiceIntent)
    }

    @Test
    fun buildNotification_usesMonochromeIconAndNativeProgressBar() {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()

        val notification = service.buildNotification(steps = 3000, goal = 6000, isPaused = false)
        assertEquals(R.drawable.ic_launcher_monochrome, notification.smallIcon.resId)
        assertEquals(6000, notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(3000, notification.extras.getInt(Notification.EXTRA_PROGRESS))
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))

        val overGoalNotification = service.buildNotification(steps = 9500, goal = 6000, isPaused = false)
        assertEquals(6000, overGoalNotification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(6000, overGoalNotification.extras.getInt(Notification.EXTRA_PROGRESS))

        val zeroGoalNotification = service.buildNotification(steps = 500, goal = 0, isPaused = false)
        assertEquals(0, zeroGoalNotification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))

        controller.destroy()
    }

    @Test
    fun buildNotification_respectsLockScreenPrivacySetting() {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()

        val publicNotification = service.buildNotification(
            steps = 4250,
            goal = 6000,
            isPaused = false,
            lockScreenPrivacy = false
        )
        assertEquals(NotificationCompat.VISIBILITY_PUBLIC, publicNotification.visibility)
        assertNull(publicNotification.publicVersion)

        val privateActiveNotification = service.buildNotification(
            steps = 4250,
            goal = 6000,
            isPaused = false,
            lockScreenPrivacy = true
        )
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, privateActiveNotification.visibility)
        val activePublicVersion = privateActiveNotification.publicVersion
        assertNotNull(activePublicVersion)
        assertEquals(R.drawable.ic_launcher_monochrome, activePublicVersion!!.smallIcon.resId)
        val activePublicTitle = activePublicVersion.extras.getString(Notification.EXTRA_TITLE) ?: ""
        val activePublicText = activePublicVersion.extras.getString(Notification.EXTRA_TEXT) ?: ""
        assertEquals("Nordic Step Counter", activePublicTitle)
        assertEquals("Tracking active", activePublicText)
        assertFalse(activePublicTitle.contains("4,250") || activePublicTitle.contains("4250"))
        assertFalse(activePublicText.contains("4,250") || activePublicText.contains("4250"))
        assertFalse(activePublicText.contains("6,000") || activePublicText.contains("70%"))

        val privatePausedNotification = service.buildNotification(
            steps = 4250,
            goal = 6000,
            isPaused = true,
            lockScreenPrivacy = true
        )
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, privatePausedNotification.visibility)
        val pausedPublicText = privatePausedNotification.publicVersion?.extras?.getString(Notification.EXTRA_TEXT) ?: ""
        assertEquals("Tracking paused", pausedPublicText)

        controller.destroy()
    }

    @Test
    fun profileObserver_refreshesNotificationWhenPrivacyOrGoalChanges(): Unit = runBlocking {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()
        service.currentDateProvider = { fakeCurrentDate }

        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )
        withTimeout(5000) {
            while (repository.getDailyRecordDirect(fakeCurrentDate) == null) {
                delay(10)
            }
        }

        val notificationManager = application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        repository.updateLockScreenPrivacyEnabled(true)
        repository.updateDailyGoal(10_000)

        val updatedNotif = withTimeout(5000) {
            while (true) {
                val notif = shadowOf(notificationManager).getNotification(StepCounterService.NOTIFICATION_ID)
                if (notif != null &&
                    notif.visibility == NotificationCompat.VISIBILITY_PRIVATE &&
                    notif.publicVersion != null &&
                    notif.extras.getInt(Notification.EXTRA_PROGRESS_MAX) == 10_000
                ) {
                    return@withTimeout notif
                }
                delay(10)
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, updatedNotif.visibility)
        assertEquals(10_000, updatedNotif.extras.getInt(Notification.EXTRA_PROGRESS_MAX))

        controller.destroy()
    }

    @Test
    fun goalMilestoneNotification_firesOncePerDayWhenGoalReachedAndRespectsPrivacy(): Unit = runBlocking {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        repository.updateDailyGoal(1000)
        repository.updateGoalNotificationEnabled(true)
        repository.updateLockScreenPrivacyEnabled(false)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()
        service.currentDateProvider = { fakeCurrentDate }

        val notificationManager = application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val goalChannel = notificationManager.getNotificationChannel(StepCounterService.GOAL_CHANNEL_ID)
        assertNotNull(goalChannel)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, goalChannel.importance)

        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )

        // Baseline + 500 steps (below goal)
        service.enqueueSensorReadingForTest(StepSensorReading(10_000L))
        service.enqueueSensorReadingForTest(StepSensorReading(10_500L))
        withTimeout(5000) {
            while (repository.getDailyRecordDirect(fakeCurrentDate)?.steps != 500) {
                delay(10)
            }
        }
        assertNull(shadowOf(notificationManager).getNotification(StepCounterService.GOAL_NOTIFICATION_ID))

        // Cross daily goal (1,200 >= 1,000) -> milestone notification fires once
        service.enqueueSensorReadingForTest(StepSensorReading(11_200L))
        val goalNotification = withTimeout(5000) {
            while (true) {
                val notif = shadowOf(notificationManager).getNotification(StepCounterService.GOAL_NOTIFICATION_ID)
                if (notif != null) return@withTimeout notif
                delay(10)
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
        assertEquals(R.drawable.ic_launcher_monochrome, goalNotification.smallIcon.resId)
        assertTrue((goalNotification.flags and Notification.FLAG_AUTO_CANCEL) != 0)
        assertEquals(NotificationCompat.VISIBILITY_PUBLIC, goalNotification.visibility)
        assertEquals(fakeCurrentDate, repository.lastGoalNotifiedDateFlow.first())

        // Cancel and send more steps on the same day -> must NOT fire again
        notificationManager.cancel(StepCounterService.GOAL_NOTIFICATION_ID)
        service.enqueueSensorReadingForTest(StepSensorReading(11_500L))
        withTimeout(5000) {
            while (repository.getDailyRecordDirect(fakeCurrentDate)?.steps != 1500) {
                delay(10)
            }
        }
        delay(50)
        assertNull(shadowOf(notificationManager).getNotification(StepCounterService.GOAL_NOTIFICATION_ID))

        // Roll over to a new day with lock-screen privacy enabled -> fires again with private visibility
        fakeCurrentDate = "2026-11-11"
        fakeNowMillis = ZonedDateTime.of(2026, 11, 11, 9, 0, 0, 0, ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        repository.updateLockScreenPrivacyEnabled(true)
        service.enqueueSensorReadingForTest(StepSensorReading(12_600L))

        val nextDayGoalNotification = withTimeout(5000) {
            while (true) {
                val notif = shadowOf(notificationManager).getNotification(StepCounterService.GOAL_NOTIFICATION_ID)
                if (notif != null) return@withTimeout notif
                delay(10)
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, nextDayGoalNotification.visibility)
        val goalPublicVersion = nextDayGoalNotification.publicVersion
        assertNotNull(goalPublicVersion)
        val goalPublicText = goalPublicVersion!!.extras.getString(Notification.EXTRA_TEXT) ?: ""
        assertFalse(goalPublicText.contains("1,100") || goalPublicText.contains("1100"))
        assertFalse(goalPublicText.contains("1,000") || goalPublicText.contains("1000"))
        assertEquals("2026-11-11", repository.lastGoalNotifiedDateFlow.first())

        controller.destroy()
    }

    @Test
    fun goalMilestoneNotification_doesNotFireWhenDisabledInProfile(): Unit = runBlocking {
        val shadowApp = shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)

        repository.updateDailyGoal(1000)
        repository.updateGoalNotificationEnabled(false)

        val controller = Robolectric.buildService(StepCounterService::class.java)
        controller.create()
        val service = controller.get()
        service.currentDateProvider = { fakeCurrentDate }

        service.onStartCommand(
            Intent(application, StepCounterService::class.java).apply {
                action = StepCounterService.ACTION_START
            },
            0,
            1
        )

        service.enqueueSensorReadingForTest(StepSensorReading(5_000L))
        service.enqueueSensorReadingForTest(StepSensorReading(6_200L))
        withTimeout(5000) {
            while (repository.getDailyRecordDirect(fakeCurrentDate)?.steps != 1200) {
                delay(10)
            }
        }
        delay(50)

        val notificationManager = application.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertNull(shadowOf(notificationManager).getNotification(StepCounterService.GOAL_NOTIFICATION_ID))
        assertEquals("", repository.lastGoalNotifiedDateFlow.first())

        controller.destroy()
    }

    @Test
    fun widgetThemeResolution_followsSystemAppearanceForDarkAndLightMode() {
        val systemProfile = UserProfile(
            appTheme = AppTheme.GRUVBOX_DARK,
            themePalette = ThemePalette.GRUVBOX,
            themeAppearance = ThemeAppearance.SYSTEM
        )

        val lightConfig = Configuration(application.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
        }
        val darkConfig = Configuration(application.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        }
        val lightContext = application.createConfigurationContext(lightConfig)
        val darkContext = application.createConfigurationContext(darkConfig)

        assertEquals(
            AppTheme.GRUVBOX_LIGHT,
            StepCounterWidgetProvider.resolveTheme(lightContext, systemProfile)
        )
        assertEquals(
            AppTheme.GRUVBOX_DARK,
            StepCounterWidgetProvider.resolveTheme(darkContext, systemProfile)
        )

        val explicitDarkProfile = UserProfile(
            appTheme = AppTheme.CATPPUCCIN_DARK,
            themePalette = ThemePalette.CATPPUCCIN,
            themeAppearance = ThemeAppearance.DARK
        )
        val explicitLightProfile = UserProfile(
            appTheme = AppTheme.TOKYONIGHT_LIGHT,
            themePalette = ThemePalette.TOKYONIGHT,
            themeAppearance = ThemeAppearance.LIGHT
        )
        assertEquals(
            AppTheme.CATPPUCCIN_DARK,
            StepCounterWidgetProvider.resolveTheme(lightContext, explicitDarkProfile)
        )
        assertEquals(
            AppTheme.TOKYONIGHT_LIGHT,
            StepCounterWidgetProvider.resolveTheme(darkContext, explicitLightProfile)
        )
    }
}
