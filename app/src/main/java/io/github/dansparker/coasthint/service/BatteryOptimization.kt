package io.github.dansparker.coasthint.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri

/**
 * Many phones throttle or stop location updates for apps in the background to save battery,
 * even with a foreground service. CoastHint has to keep receiving GPS while another app
 * (OsmAnd, Google Maps) is in front, so it asks to be exempted.
 */
object BatteryOptimization {
    fun isIgnored(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    // The direct request is allowed for apps whose core function needs continuous background
    // work; here that is GPS during navigation with another app in front.
    @SuppressLint("BatteryLife")
    fun requestIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
}
