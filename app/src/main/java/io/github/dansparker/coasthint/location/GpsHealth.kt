package io.github.dansparker.coasthint.location

/**
 * Notices when GPS fixes stop arriving (no signal, or the system throttling the app in the
 * background) and when they come back. Times are on the elapsed-realtime clock.
 */
class GpsHealth(private val lostAfterMillis: Long = 10_000) {
    private var lastFixMillis: Long? = null
    private var lostSinceMillis: Long? = null

    val isLost: Boolean get() = lostSinceMillis != null

    /** A fix arrived. Returns how long the outage lasted (ms) if GPS had been lost, else null. */
    fun onFix(nowMillis: Long): Long? {
        val lastFix = lastFixMillis
        lastFixMillis = nowMillis
        if (lostSinceMillis == null) return null
        lostSinceMillis = null
        return nowMillis - (lastFix ?: nowMillis)
    }

    /**
     * Called regularly. Returns true exactly once when no fix has arrived for [lostAfterMillis];
     * [startMillis] counts as the last fix before the first one arrives.
     */
    fun check(nowMillis: Long, startMillis: Long): Boolean {
        if (lostSinceMillis != null) return false
        if (nowMillis - (lastFixMillis ?: startMillis) < lostAfterMillis) return false
        lostSinceMillis = nowMillis
        return true
    }
}
