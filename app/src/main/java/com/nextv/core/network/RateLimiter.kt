package com.nextv.core.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coroutine-safe sliding-window rate limiter protecting Real-Debrid calls
 * with conservative headroom below the 250 req/min API limit.
 */
class RateLimiter(
    private val maxRequests: Int = REAL_DEBRID_SAFE_RPM,
    private val windowMillis: Long = DEFAULT_WINDOW_MILLIS,
    private val nowProvider: () -> Long = System::currentTimeMillis,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    private val timestamps = ArrayDeque<Long>(maxRequests.coerceAtLeast(16))

    init {
        require(maxRequests > 0) { "maxRequests must be > 0" }
        require(windowMillis > 0L) { "windowMillis must be > 0" }
    }

    suspend fun acquire() {
        while (true) {
            val waitMillis = mutex.withLock {
                val now = nowProvider()
                val cutoff = now - windowMillis
                while (timestamps.isNotEmpty() && timestamps.first() <= cutoff) {
                    timestamps.removeFirst()
                }
                if (timestamps.size < maxRequests) {
                    timestamps.addLast(now)
                    0L
                } else {
                    ((timestamps.first() + windowMillis) - now).coerceAtLeast(1L)
                }
            }
            if (waitMillis <= 0L) return
            delayFn(waitMillis)
        }
    }

    companion object {
        const val REAL_DEBRID_SAFE_RPM = 220
        const val DEFAULT_WINDOW_MILLIS = 60_000L
    }
}
