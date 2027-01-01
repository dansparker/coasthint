package io.github.dansparker.coasthint.ui

import android.os.SystemClock
import android.widget.LinearLayout
import androidx.compose.runtime.Composable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.dansparker.coasthint.R
import io.github.dansparker.coasthint.core.CalibrationResult
import io.github.dansparker.coasthint.core.CoastAdvisor
import io.github.dansparker.coasthint.core.CoastMeasurement
import io.github.dansparker.coasthint.core.CoastMode
import io.github.dansparker.coasthint.core.DrivingState
import io.github.dansparker.coasthint.core.NavInfo
import io.github.dansparker.coasthint.core.TurnType
import io.github.dansparker.coasthint.core.UpcomingEvent
import io.github.dansparker.coasthint.core.kmhToMps
import io.github.dansparker.coasthint.location.Satellites
import io.github.dansparker.coasthint.osmand.NavSample
import io.github.dansparker.coasthint.osmand.OsmAndStatus
import io.github.dansparker.coasthint.output.CameraSignView
import io.github.dansparker.coasthint.output.LimitSignView
import io.github.dansparker.coasthint.roaddb.Bounds
import io.github.dansparker.coasthint.roaddb.InstalledRoadDb
import io.github.dansparker.coasthint.roaddb.RoadDbInfo
import io.github.dansparker.coasthint.service.CalibrationState
import io.github.dansparker.coasthint.service.CueRecord
import io.github.dansparker.coasthint.service.LiveState
import io.github.dansparker.coasthint.settings.AppSettings
import io.github.dansparker.coasthint.settings.CueSound
import io.github.dansparker.coasthint.settings.OutputSettings
import io.github.dansparker.coasthint.speedlimit.Maxspeed
import io.github.dansparker.coasthint.speedlimit.RoadDataSource
import io.github.dansparker.coasthint.speedlimit.RoadWay
import io.github.dansparker.coasthint.speedlimit.SpeedLimitInfo
import io.github.dansparker.coasthint.speedlimit.SpeedLimitStatus
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Renders every screen with realistic sample data (JUnit 4, as Paparazzi requires).
 * `./gradlew :app:recordPaparazziDebug` writes the images to app/src/test/snapshots.
 */
class ScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(screenHeight = 3200))

    private fun snap(content: @Composable () -> Unit) = paparazzi.snapshot { CoastHintTheme { content() } }

    /** The settings page is long; render it in full. */
    private fun snapTall(content: @Composable () -> Unit) {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_6.copy(screenHeight = 5600))
        snap(content)
    }

    /** Driving at 72 km/h towards a 50 zone, with a right turn further ahead. */
    private val driving: LiveState = run {
        val state = DrivingState(kmhToMps(72.0), 0.05)
        val nav = NavInfo(distanceToM = 640, turnType = TurnType.TR)
        val limit = UpcomingEvent.SpeedLimit(312.0, 50, 1_298_760_985, 47.24, 9.53)
        LiveState(
            running = true,
            satellites = Satellites(used = 11, visible = 29),
            osmAnd = OsmAndStatus.Connected("net.osmand.plus"),
            navigation = NavSample(nav, SystemClock.elapsedRealtime() - 400),
            driving = state,
            speedLimit = SpeedLimitInfo(
                road = RoadWay(25_341_601, listOf(1, 2), "primary", maxspeedForward = Maxspeed.Limit(80), name = "Landstrasse"),
                current = Maxspeed.Limit(80),
                ahead = limit,
            ),
            speedLimitStatus = SpeedLimitStatus.Ready(134, RoadDataSource.OFFLINE),
            evaluation = CoastAdvisor().evaluate(state, nav, limit),
            lastCue = CueRecord(UpcomingEvent.Maneuver("m1", 180.0, TurnType.TL), SystemClock.elapsedRealtime() - 95_000),
            voiceLog = listOf("Nach 600 Metern rechts abbiegen", "Dem Straßenverlauf 2 Kilometer folgen"),
        )
    }

    private val settings = AppSettings(
        output = OutputSettings(sound = CueSound.SPEECH, vibration = false),
        calibrations = mapOf(
            CoastMode.ENGINE_BRAKING to listOf(
                CoastMeasurement(0.58, kmhToMps(82.0), kmhToMps(51.0), 15.0, 0.97),
                CoastMeasurement(0.52, kmhToMps(63.0), kmhToMps(38.0), 13.0, 0.95),
            ),
        ),
    )

    @Test
    fun status() = snap {
        StatusScreen(driving, permissionDenied = false, onStart = {}, onStop = {}, onTestCue = {}, onNavigate = {})
    }

    @Test
    fun statusOsmAndNotAuthorized() = snap {
        StatusScreen(
            driving.copy(osmAnd = OsmAndStatus.NotAuthorized("net.osmand.plus")),
            permissionDenied = false, onStart = {}, onStop = {}, onTestCue = {}, onNavigate = {},
        )
    }

    @Test
    fun statusBatteryRestrictedNoGps() = snap {
        StatusScreen(
            driving.copy(gpsLost = true),
            permissionDenied = false, onStart = {}, onStop = {}, onTestCue = {}, onNavigate = {},
            batteryRestricted = true,
            popupBlocked = true,
        )
    }

    @Test
    fun statusStopped() = snap {
        StatusScreen(LiveState(), permissionDenied = false, onStart = {}, onStop = {}, onTestCue = {}, onNavigate = {})
    }

    @Test
    fun limitSigns() {
        val context = paparazzi.context
        val row = LinearLayout(context)
        val signs = listOf(50 to R.string.popup_speeding, 100 to R.string.popup_distance)
        for ((limit, caption) in signs) row.addView(LimitSignView(context, limit, context.getString(caption, 1_150)))
        row.addView(CameraSignView(context, context.getString(R.string.popup_distance, 300)))
        paparazzi.snapshot(row)
    }

    @Test
    fun settings() = snapTall {
        SettingsScreen(settings, driving = false, onUpdate = {}, onBack = {})
    }

    @Test
    fun settingsWhileDriving() = snapTall {
        SettingsScreen(settings, driving = true, onUpdate = {}, onBack = {})
    }

    @Test
    fun debug() = snap {
        DebugScreen(driving, onClose = {})
    }

    @Test
    fun calibration() = snap {
        CalibrationScreen(
            state = driving.copy(
                calibration = CalibrationState(
                    mode = CoastMode.ENGINE_BRAKING,
                    lastResult = CalibrationResult.Success(settings.measurements(CoastMode.ENGINE_BRAKING).first()),
                ),
            ),
            settings = settings,
            onStart = {},
            onStop = {},
            onClear = {},
            onBack = {},
        )
    }

    @Test
    fun offlineData() = snap {
        OfflineDataScreen(
            state = OfflineDataState(
                installed = listOf(
                    InstalledRoadDb(
                        "austria", 118_000_000,
                        RoadDbInfo(1, "austria-latest.osm.pbf", "2026-11-20T21:14:03Z", 842_517, Bounds(46.37, 9.53, 49.02, 17.16)),
                        null,
                    ),
                    InstalledRoadDb(
                        "liechtenstein", 491_520,
                        RoadDbInfo(1, "liechtenstein-latest.osm.pbf", "2026-11-06T21:50:11Z", 2_319, Bounds(47.05, 9.47, 47.27, 9.64)),
                        null,
                    ),
                ),
                message = "Importiert: austria",
            ),
            onImport = {},
            onDelete = {},
            onBack = {},
        )
    }

    @Test
    fun trips() = snap {
        TripsScreen(
            trips = listOf("trip-20261127-173512.csv", "trip-20261125-081044.csv").map { File(it) },
            onShare = {},
            onBack = {},
        )
    }
}
