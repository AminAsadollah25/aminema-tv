package com.amin.tvos.data.model

import kotlinx.serialization.Serializable

/** Result of one deliberate live-channel probe. No media URL is retained. */
@Serializable
enum class LiveHealthStatus {
    UNKNOWN,
    ACTIVE,
    INACTIVE
}

@Serializable
data class LiveChannelHealth(
    val status: LiveHealthStatus = LiveHealthStatus.UNKNOWN,
    val checkedAt: Long = 0L,
    // An inconclusive attempt must not change the timestamp of the last success.
    val lastAttemptAt: Long = 0L,
    // Legacy INACTIVE values also represented timeouts. Only explicit failures may be shown in red.
    val definitiveFailure: Boolean = false
) {
    val isDefinitiveFailure: Boolean get() = status == LiveHealthStatus.INACTIVE && definitiveFailure
}
