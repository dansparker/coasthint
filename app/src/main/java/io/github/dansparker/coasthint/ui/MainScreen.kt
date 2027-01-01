package io.github.dansparker.coasthint.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.dansparker.coasthint.R
import io.github.dansparker.coasthint.core.kmhToMps
import io.github.dansparker.coasthint.core.mpsToKmh
import io.github.dansparker.coasthint.osmand.OsmAndPermissions
import io.github.dansparker.coasthint.osmand.OsmAndStatus
import io.github.dansparker.coasthint.output.LimitPopup
import io.github.dansparker.coasthint.service.BatteryOptimization
import io.github.dansparker.coasthint.service.LiveState
import io.github.dansparker.coasthint.speedlimit.SpeedLimitStatus
import kotlin.math.roundToInt

internal enum class Screen { STATUS, SETTINGS, CALIBRATION, TRIPS, OFFLINE, DEBUG }

/** Settings may only be changed while (almost) standing still. */
private val DRIVING_SPEED_MPS = kmhToMps(5.0)

@Composable
fun MainScreen(viewModel: MainViewModel = viewModel()) {
    var screen by rememberSaveable { mutableStateOf(Screen.STATUS) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val trips by viewModel.trips.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    // Re-checked whenever the app comes back to the front, e.g. after the system dialog.
    var batteryRestricted by remember { mutableStateOf(!BatteryOptimization.isIgnored(context)) }
    var popupAllowed by remember { mutableStateOf(LimitPopup.isAllowed(context)) }
    LifecycleResumeEffect(Unit) {
        batteryRestricted = !BatteryOptimization.isIgnored(context)
        popupAllowed = LimitPopup.isAllowed(context)
        onPauseOrDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        // Notifications are optional; precise location is required.
        permissionDenied = result[Manifest.permission.ACCESS_FINE_LOCATION] != true
        if (!permissionDenied) viewModel.start()
    }
    val requestStart = {
        val permissions = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }

    // OsmAnd's permission dialog; whatever the answer, check the access again right away.
    var grantDialogMissing by rememberSaveable { mutableStateOf(false) }
    val grantLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.retryOsmAnd()
    }
    val requestOsmAndAccess: (String) -> Unit = { pkg ->
        try {
            grantLauncher.launch(OsmAndPermissions.requestIntent(pkg))
        } catch (_: ActivityNotFoundException) {
            // Older OsmAnd without the dialog: only the manual way through its menu remains.
            grantDialogMissing = true
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importOffline(uri)
    }

    if (screen != Screen.STATUS) BackHandler { screen = Screen.STATUS }
    val back = { screen = Screen.STATUS }
    val current = settings
    when (screen) {
        Screen.STATUS -> StatusScreen(
            state = state,
            permissionDenied = permissionDenied,
            onStart = requestStart,
            onStop = viewModel::stop,
            onTestCue = viewModel::playTestCue,
            onGrantOsmAnd = requestOsmAndAccess,
            batteryRestricted = batteryRestricted,
            onLiftBatteryRestriction = {
                try {
                    context.startActivity(BatteryOptimization.requestIntent(context))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            },
            popupBlocked = current?.output?.limitPopup == true && !popupAllowed,
            onAllowPopup = {
                try {
                    context.startActivity(LimitPopup.requestIntent(context))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                }
            },
            onExit = {
                // Stop the service (and its notification), then close the app and its task.
                viewModel.stop()
                activity?.finishAndRemoveTask()
            },
            grantDialogMissing = grantDialogMissing,
            onNavigate = { screen = it },
        )
        Screen.SETTINGS -> if (current != null) {
            val driving = state.running && (state.driving?.speedMps ?: 0.0) >= DRIVING_SPEED_MPS
            SettingsScreen(
                current,
                driving = driving,
                onUpdate = viewModel::updateSettings,
                onBack = back,
                onTestWarning = viewModel::playTestWarning,
                onTestCamera = viewModel::playTestCamera,
            )
        }
        Screen.CALIBRATION -> if (current != null) {
            CalibrationScreen(
                state = state,
                settings = current,
                onStart = viewModel::startCalibration,
                onStop = viewModel::stopCalibration,
                onClear = viewModel::clearCalibration,
                onBack = back,
            )
        }
        Screen.TRIPS -> {
            LaunchedEffect(Unit) { viewModel.refreshTrips() }
            val shareTitle = stringResource(R.string.trips_share_title)
            TripsScreen(
                trips = trips,
                onShare = { file ->
                    context.startActivity(Intent.createChooser(viewModel.shareIntent(file), shareTitle))
                },
                onBack = back,
            )
        }
        Screen.OFFLINE -> {
            LaunchedEffect(Unit) { viewModel.refreshOffline() }
            OfflineDataScreen(
                state = offline,
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onDelete = viewModel::deleteOffline,
                onBack = back,
            )
        }
        Screen.DEBUG -> DebugScreen(state, onClose = back)
    }
}

@Composable
internal fun StatusScreen(
    state: LiveState,
    permissionDenied: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onTestCue: () -> Unit,
    onNavigate: (Screen) -> Unit,
    onGrantOsmAnd: (String) -> Unit = {},
    grantDialogMissing: Boolean = false,
    onExit: () -> Unit = {},
    batteryRestricted: Boolean = false,
    onLiftBatteryRestriction: () -> Unit = {},
    popupBlocked: Boolean = false,
    onAllowPopup: () -> Unit = {},
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(if (state.running) R.string.service_running else R.string.service_stopped),
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.running) {
                Text(osmAndStatusText(state.osmAnd))
                // Without loaded speed limits there are no coast cues for them: show why at a glance.
                val limits = state.speedLimitStatus
                Text(
                    speedLimitStatusText(limits),
                    color = if (limits is SpeedLimitStatus.Failed) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
            if (state.running) {
                val driving = state.driving
                val used = state.satellites?.used ?: 0
                when {
                    state.gpsLost -> Text(stringResource(R.string.gps_lost, used), color = MaterialTheme.colorScheme.error)
                    driving == null -> Text(stringResource(R.string.gps_searching, used))
                    else -> Text(stringResource(R.string.gps_ok, mpsToKmh(driving.speedMps).roundToInt(), used))
                }
            }
            if (batteryRestricted) {
                Text(stringResource(R.string.battery_restricted), color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = onLiftBatteryRestriction) {
                    Text(stringResource(R.string.action_battery_unrestricted))
                }
            }
            if (popupBlocked) {
                Text(stringResource(R.string.popup_not_allowed))
                OutlinedButton(onClick = onAllowPopup) { Text(stringResource(R.string.action_allow_popup)) }
            }
            val osmAnd = state.osmAnd
            if (state.running && osmAnd is OsmAndStatus.NotAuthorized) {
                Text(stringResource(R.string.osmand_grant_explanation), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { onGrantOsmAnd(osmAnd.packageName) }) {
                    Text(stringResource(R.string.action_osmand_grant))
                }
                if (grantDialogMissing) {
                    Text(stringResource(R.string.osmand_grant_manual), color = MaterialTheme.colorScheme.error)
                }
            }
            if (permissionDenied) {
                Text(
                    stringResource(R.string.permission_location_denied),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.running) {
                    Button(onClick = onStop) { Text(stringResource(R.string.action_stop)) }
                } else {
                    Button(onClick = onStart) { Text(stringResource(R.string.action_start)) }
                }
                OutlinedButton(onClick = onTestCue) { Text(stringResource(R.string.action_test_cue)) }
            }
            OutlinedButton(onClick = { onNavigate(Screen.SETTINGS) }) { Text(stringResource(R.string.nav_settings)) }
            OutlinedButton(onClick = { onNavigate(Screen.CALIBRATION) }) { Text(stringResource(R.string.nav_calibration)) }
            OutlinedButton(onClick = { onNavigate(Screen.TRIPS) }) { Text(stringResource(R.string.nav_trips)) }
            OutlinedButton(onClick = { onNavigate(Screen.OFFLINE) }) { Text(stringResource(R.string.nav_offline)) }
            OutlinedButton(onClick = { onNavigate(Screen.DEBUG) }) { Text(stringResource(R.string.debug_open)) }
            TextButton(onClick = onExit) { Text(stringResource(R.string.action_exit)) }
            Column {
                Text(
                    stringResource(R.string.copyright),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.terrain_attribution),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.osm_attribution),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun osmAndStatusText(status: OsmAndStatus): String = when (status) {
    OsmAndStatus.Stopped -> stringResource(R.string.osmand_stopped)
    OsmAndStatus.NotInstalled -> stringResource(R.string.osmand_not_installed)
    OsmAndStatus.Connecting -> stringResource(R.string.osmand_connecting)
    is OsmAndStatus.Connected -> stringResource(R.string.osmand_connected, status.packageName)
    is OsmAndStatus.NotAuthorized -> stringResource(R.string.osmand_not_authorized)
    is OsmAndStatus.Retrying ->
        stringResource(R.string.osmand_retrying, status.reason, status.delayMillis / 1000)
}

@Preview(showBackground = true)
@Composable
private fun StatusScreenPreview() {
    CoastHintTheme {
        StatusScreen(
            state = LiveState(running = true, osmAnd = OsmAndStatus.Connected("net.osmand.plus")),
            permissionDenied = false,
            onStart = {},
            onStop = {},
            onTestCue = {},
            onNavigate = {},
        )
    }
}
