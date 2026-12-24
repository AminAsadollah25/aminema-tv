package com.amin.tvos.browser

/**
 * Where a FarsiLand title continues, and when its position may be saved. No timers or I/O:
 * the activity's own poll drives it. The site keeps no position of its own.
 */
internal class FarsiLandResume(private val startAtMs: Long) {
    private var target = startAtMs.takeIf { it >= MIN_MS } ?: 0L
    private var tries = 0
    private var lastTryAt = 0L
    private var savedAt = 0L
    var positionMs = 0L
        private set
    var durationMs = 0L
        private set

    /** True until the player has reached the saved place (or gave up trying). */
    val waiting: Boolean get() = target > 0L

    /** After a retry of the page: continue where this viewing had come to. */
    fun restart() {
        target = maxOf(positionMs, startAtMs.takeIf { positionMs == 0L } ?: 0L).takeIf { it >= MIN_MS } ?: 0L
        tries = 0
        lastTryAt = 0L
    }

    /** Seconds to seek to now, or null when nothing has to be done. */
    fun observe(timeSec: Double, durationSec: Double, now: Long): Double? {
        if (!timeSec.isFinite() || timeSec < 0) return null
        val duration = if (durationSec.isFinite() && durationSec > 0) (durationSec * 1000).toLong() else 0L
        if (target > 0L) {
            if (duration == 0L) return null
            val there = timeSec * 1000 >= target - NEAR_MS
            if (there || target >= duration * FINISHED || tries >= MAX_TRIES && now - lastTryAt >= RETRY_MS) target = 0L
            else if (tries < MAX_TRIES && (tries == 0 || now - lastTryAt >= RETRY_MS)) {
                tries++
                lastTryAt = now
                return (target - BACK_MS).coerceAtLeast(0L) / 1000.0
            }
            if (target > 0L) return null
        }
        positionMs = (timeSec * 1000).toLong()
        if (duration > 0L) durationMs = duration
        return null
    }

    /** An accidental open leaves no trace; later the place is saved every ten seconds. */
    fun shouldSave(now: Long, leaving: Boolean = false): Boolean {
        if (waiting || positionMs < MIN_MS || durationMs <= 0L) return false
        if (!leaving && now - savedAt < SAVE_EVERY_MS) return false
        savedAt = now
        return true
    }

    companion object {
        const val MIN_MS = 15_000L
        const val FINISHED = 0.96
        private const val BACK_MS = 3_000L
        private const val NEAR_MS = 10_000L
        private const val RETRY_MS = 4_000L
        private const val MAX_TRIES = 3
        private const val SAVE_EVERY_MS = 10_000L
    }
}
