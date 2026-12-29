package io.github.dansparker.coasthint.location

/**
 * Turns the fixes of both sources into one usable stream: the GPS chip wins, Google's location
 * service fills in while the chip is silent. Only fixes with a speed are usable, and time never
 * runs backwards when the source changes.
 */
class FixSelector(private val chipSilentAfterMillis: Long = 3_000) {
    private var lastUsedMillis: Long? = null
    private var lastChipMillis: Long? = null

    fun accept(fix: PositionFix): Boolean {
        if (fix.speedMps == null) return false
        if (lastUsedMillis?.let { fix.elapsedMillis <= it } == true) return false
        when (fix.source) {
            FixSource.GPS -> lastChipMillis = fix.elapsedMillis
            FixSource.FUSED ->
                if (lastChipMillis?.let { fix.elapsedMillis - it <= chipSilentAfterMillis } == true) return false
        }
        lastUsedMillis = fix.elapsedMillis
        return true
    }
}
