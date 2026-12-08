package com.amin.tvos.data

import com.amin.tvos.data.model.LiveChannelHealth
import com.amin.tvos.data.model.LiveHealthStatus

/** Failure to observe playback is not an outage. */
internal fun reconcileLiveHealth(
    previous: LiveChannelHealth?,
    observed: LiveHealthStatus,
    now: Long,
    definitiveFailure: Boolean = false
): LiveChannelHealth = when {
    observed == LiveHealthStatus.ACTIVE -> LiveChannelHealth(observed, now, now)
    observed == LiveHealthStatus.INACTIVE && definitiveFailure ->
        LiveChannelHealth(observed, now, now, definitiveFailure = true)
    // Keep the last definite timestamp for history, but expose the result of this attempt.
    else -> LiveChannelHealth(LiveHealthStatus.UNKNOWN, previous?.checkedAt ?: 0L, now)
}

/** Old INACTIVE records were produced by timeouts, not verified channel outages. */
internal fun normalizeStoredLiveHealth(value: LiveChannelHealth): LiveChannelHealth =
    if (value.status == LiveHealthStatus.INACTIVE && !value.isDefinitiveFailure) value.copy(status = LiveHealthStatus.UNKNOWN)
    else value

/** Only explicit removal of the configured channel page, not of its optional embed. */
internal fun isDefinitiveLivePageFailure(
    statusCode: Int,
    failedUrl: String,
    configuredPageUrl: String
): Boolean = configuredPageUrl.isNotBlank() && failedUrl == configuredPageUrl &&
    (statusCode == 404 || statusCode == 410)

internal fun liveHealthIsFresh(value: LiveChannelHealth?, now: Long): Boolean {
    val timestamp = value?.let { maxOf(it.checkedAt, it.lastAttemptAt) } ?: return false
    return timestamp > 0L && now - timestamp in 0 until 30 * 60 * 1_000L
}
