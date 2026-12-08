package com.amin.tvos.data

import android.app.Application
import com.amin.tvos.data.model.LiveHealthStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application-owned record of what real playback showed for each live route.
 * There is no hidden background scanner: a channel is marked only when the user tunes it.
 */
class LiveChannelHealthCoordinator(application: Application) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val repository = LiveChannelHealthRepository(application)

    val health = repository.health

    /** Real user playback is the only evidence recorded. */
    fun recordPlayback(key: String) {
        scope.launch { repository.record(key, LiveHealthStatus.ACTIVE) }
    }

    fun recordPlaybackFailure(key: String, definitive: Boolean) {
        scope.launch {
            repository.record(
                key, if (definitive) LiveHealthStatus.INACTIVE else LiveHealthStatus.UNKNOWN,
                definitiveFailure = definitive
            )
        }
    }

    /** Drops readings for routes that are no longer in the bundled catalog. */
    fun retainOnly(keys: Set<String>) {
        if (keys.isEmpty()) return
        scope.launch { repository.retainOnly(keys) }
    }
}
