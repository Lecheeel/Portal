package com.system.location.service.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** One worker and one replaceable input. Claim the input only after acquiring the runtime lock. */
internal class MotionQueue {
    class Input(val generation: Long, val nanos: Long, val bearing: Double, val moving: Boolean, val strength: Double) {
        val result = CompletableDeferred<Boolean>()
    }

    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val latest = MutableStateFlow<Input?>(null)
    val preview = latest.asStateFlow()
    @Volatile private var pending: Input? = null

    @Synchronized fun offer(input: Input): Deferred<Boolean> {
        val replaced = pending
        pending = input
        latest.value = input
        changes.trySend(Unit)
        replaced?.result?.complete(false)
        return input.result
    }

    @Synchronized private fun take(): Input? = pending.also { pending = null }

    /** Bound fast backends to 30 Hz during drags; a release wakes the worker immediately. */
    suspend fun run(now: () -> Long, submit: suspend () -> Unit) {
        var next = 0L
        for (signal in changes) {
            val wait = next - now()
            if (wait > 0 && pending?.moving == true) {
                withTimeoutOrNull(wait) {
                    while (pending?.moving == true) changes.receive()
                }
            }
            if (pending == null) continue
            next = now() + 33L
            submit()
        }
    }

    suspend fun applyLatest(apply: suspend (Input) -> Boolean): Boolean {
        val input = take() ?: return false
        try {
            val accepted = apply(input)
            input.result.complete(accepted)
            return accepted
        } catch (error: Throwable) {
            input.result.completeExceptionally(error)
            throw error
        } finally {
            latest.compareAndSet(input, null)
        }
    }
}
