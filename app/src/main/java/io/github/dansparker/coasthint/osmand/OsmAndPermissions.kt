package io.github.dansparker.coasthint.osmand

import android.content.Intent

/** Outcome of subscribing to OsmAnd's navigation updates. */
enum class Registration { OK, NOT_AUTHORIZED, FAILED }

/**
 * OsmAnd returns a callback id (>= 0) on success, -1 if the app is not enabled under
 * "connected apps" or lacks the "navigation" permission group, and other negative codes
 * (e.g. -2 UNKNOWN_API_ERROR) on errors.
 */
fun classifyRegistration(callbackId: Long): Registration = when {
    callbackId >= 0 -> Registration.OK
    callbackId == -1L -> Registration.NOT_AUTHORIZED
    else -> Registration.FAILED
}

/**
 * Since October 2026 OsmAnd only serves apps the user has enabled and granted permission groups.
 * This intent opens OsmAnd's dialog asking for the "navigation" group (needed for navigation
 * updates and voice prompts); start it with startActivityForResult so OsmAnd knows the caller.
 */
object OsmAndPermissions {
    private const val ACTION_REQUEST_PERMISSIONS = "net.osmand.aidl.REQUEST_PERMISSIONS"
    private const val EXTRA_GROUPS = "groups"
    const val NAVIGATION_GROUP = "navigation"

    fun requestIntent(osmAndPackage: String): Intent =
        Intent(ACTION_REQUEST_PERMISSIONS)
            .setPackage(osmAndPackage)
            .putExtra(EXTRA_GROUPS, arrayOf(NAVIGATION_GROUP))
}
