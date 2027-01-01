package io.github.dansparker.coasthint.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.dansparker.coasthint.core.CoastMeasurement
import io.github.dansparker.coasthint.core.CoastMode
import io.github.dansparker.coasthint.core.CoastSettings
import io.github.dansparker.coasthint.core.SpeedWarningSettings
import io.github.dansparker.coasthint.speedlimit.SpeedCameraSettings
import io.github.dansparker.coasthint.speedlimit.SpeedLimitSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Persists [AppSettings] in a Preferences DataStore. */
class SettingsRepository(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.settingsStore)

    val settings: Flow<AppSettings> = store.data.map(::read)

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs -> write(prefs, transform(read(prefs))) }
    }

    suspend fun addMeasurement(mode: CoastMode, measurement: CoastMeasurement) = update { s ->
        s.copy(calibrations = s.calibrations + (mode to s.measurements(mode) + measurement))
    }

    suspend fun clearMeasurements(mode: CoastMode) = update { s -> s.copy(calibrations = s.calibrations - mode) }

    private fun read(p: Preferences): AppSettings {
        val d = CoastSettings()
        // All values are stored on every change. Without this, a changed default would never
        // reach anyone who once touched any setting.
        val version = p[DEFAULTS_VERSION] ?: 1
        fun stored(key: Preferences.Key<Double>, oldDefault: Double, changedIn: Int) =
            p[key]?.takeUnless { version < changedIn && it == oldDefault }
        val coast = CoastSettings(
            mode = p[MODE]?.let { runCatching { CoastMode.valueOf(it) }.getOrNull() } ?: d.mode,
            engineBrakingDecelerationMps2 = stored(DECEL_ENGINE, oldDefault = 0.6, changedIn = 3) ?: d.engineBrakingDecelerationMps2,
            sailingDecelerationMps2 = p[DECEL_SAILING] ?: d.sailingDecelerationMps2,
            useQuadraticModel = p[USE_QUADRATIC] ?: d.useQuadraticModel,
            reactionTimeS = stored(REACTION, oldDefault = 2.0, changedIn = 2) ?: d.reactionTimeS,
            marginM = p[MARGIN] ?: d.marginM,
            speedToleranceKmh = p[TOLERANCE] ?: d.speedToleranceKmh,
            turnTargetKmh = p[TARGET_TURN] ?: d.turnTargetKmh,
            sharpTurnTargetKmh = p[TARGET_SHARP] ?: d.sharpTurnTargetKmh,
            // Stored as 0 when slight turns should not cue.
            slightTurnTargetKmh = p[TARGET_SLIGHT]?.takeIf { it > 0 } ?: d.slightTurnTargetKmh,
            roundaboutTargetKmh = p[TARGET_ROUNDABOUT] ?: d.roundaboutTargetKmh,
        )
        val output = OutputSettings(
            sound = p[OUT_SOUND]?.let { runCatching { CueSound.valueOf(it) }.getOrNull() } ?: legacySound(p),
            vibration = p[OUT_VIBRATION] ?: false,
            limitPopup = p[OUT_POPUP] ?: OutputSettings().limitPopup,
        )
        return AppSettings(
            coast = coast,
            useSlope = p[USE_SLOPE] ?: AppSettings().useSlope,
            output = output,
            speedCameras = SpeedCameraSettings(enabled = p[CAMERAS_ENABLED] ?: SpeedCameraSettings().enabled),
            speedWarning = SpeedWarningSettings(
                enabled = p[WARN_ENABLED] ?: SpeedWarningSettings().enabled,
                toleranceKmh = stored(WARN_TOLERANCE, oldDefault = 7.0, changedIn = 2) ?: SpeedWarningSettings().toleranceKmh,
            ),
            speedLimitSource = p[LIMIT_SOURCE]?.let { runCatching { SpeedLimitSource.valueOf(it) }.getOrNull() }
                ?: SpeedLimitSource.AUTO,
            overpassServer = p[OVERPASS]?.takeIf { it.isNotBlank() } ?: AppSettings().overpassServer,
            tripLogEnabled = p[TRIP_LOG] ?: true,
            calibrations = CoastMode.entries.associateWith { MeasurementCodec.decode(p[calibrationKey(it)]) }
                .filterValues { it.isNotEmpty() },
        )
    }

    private fun write(p: MutablePreferences, s: AppSettings) {
        val c = s.coast
        p[DEFAULTS_VERSION] = 3
        p[MODE] = c.mode.name
        p[DECEL_ENGINE] = c.engineBrakingDecelerationMps2
        p[DECEL_SAILING] = c.sailingDecelerationMps2
        p[USE_QUADRATIC] = c.useQuadraticModel
        p[USE_SLOPE] = s.useSlope
        p[REACTION] = c.reactionTimeS
        p[MARGIN] = c.marginM
        p[TOLERANCE] = c.speedToleranceKmh
        c.turnTargetKmh?.let { p[TARGET_TURN] = it }
        c.sharpTurnTargetKmh?.let { p[TARGET_SHARP] = it }
        p[TARGET_SLIGHT] = c.slightTurnTargetKmh ?: 0.0
        c.roundaboutTargetKmh?.let { p[TARGET_ROUNDABOUT] = it }
        p[OUT_SOUND] = s.output.sound.name
        p.remove(LEGACY_OUT_TONE)
        p.remove(LEGACY_OUT_SPEECH)
        p[OUT_VIBRATION] = s.output.vibration
        p[OUT_POPUP] = s.output.limitPopup
        p[WARN_ENABLED] = s.speedWarning.enabled
        p[WARN_TOLERANCE] = s.speedWarning.toleranceKmh
        p[CAMERAS_ENABLED] = s.speedCameras.enabled
        p[LIMIT_SOURCE] = s.speedLimitSource.name
        p[OVERPASS] = s.overpassServer.trim()
        p[TRIP_LOG] = s.tripLogEnabled
        CoastMode.entries.forEach { mode -> p[calibrationKey(mode)] = MeasurementCodec.encode(s.measurements(mode)) }
    }

    /** Versions up to 0.1 stored tone and speech as two switches. */
    private fun legacySound(p: Preferences): CueSound =
        if (p[LEGACY_OUT_SPEECH] == true && p[LEGACY_OUT_TONE] == false) CueSound.SPEECH else CueSound.TONE

    private companion object {
        val DEFAULTS_VERSION = intPreferencesKey("defaults_version")
        val MODE = stringPreferencesKey("mode")
        val DECEL_ENGINE = doublePreferencesKey("decel_engine_braking")
        val DECEL_SAILING = doublePreferencesKey("decel_sailing")
        val USE_QUADRATIC = booleanPreferencesKey("use_quadratic_model")
        val USE_SLOPE = booleanPreferencesKey("use_slope")
        val REACTION = doublePreferencesKey("reaction_time_s")
        val MARGIN = doublePreferencesKey("margin_m")
        val TOLERANCE = doublePreferencesKey("speed_tolerance_kmh")
        val TARGET_TURN = doublePreferencesKey("target_turn_kmh")
        val TARGET_SHARP = doublePreferencesKey("target_sharp_turn_kmh")
        val TARGET_SLIGHT = doublePreferencesKey("target_slight_turn_kmh")
        val TARGET_ROUNDABOUT = doublePreferencesKey("target_roundabout_kmh")
        val OUT_SOUND = stringPreferencesKey("output_sound")
        val LEGACY_OUT_TONE = booleanPreferencesKey("output_tone")
        val LEGACY_OUT_SPEECH = booleanPreferencesKey("output_speech")
        val OUT_VIBRATION = booleanPreferencesKey("output_vibration")
        val OUT_POPUP = booleanPreferencesKey("output_limit_popup")
        val WARN_ENABLED = booleanPreferencesKey("speed_warning_enabled")
        val WARN_TOLERANCE = doublePreferencesKey("speed_warning_tolerance_kmh")
        val CAMERAS_ENABLED = booleanPreferencesKey("speed_cameras_enabled")
        val LIMIT_SOURCE = stringPreferencesKey("speed_limit_source")
        val OVERPASS = stringPreferencesKey("overpass_server")
        val TRIP_LOG = booleanPreferencesKey("trip_log")

        fun calibrationKey(mode: CoastMode) = stringPreferencesKey("calibration_${mode.name.lowercase()}")
    }
}
