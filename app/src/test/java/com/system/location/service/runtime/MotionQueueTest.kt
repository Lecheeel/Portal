package com.system.location.service.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class MotionQueueTest {
    private fun move(n: Long, moving: Boolean = true) = MotionQueue.Input(1, n, 90.0, moving, 1.0)

    @Test fun releaseReplacesEveryMoveWaitingBehindSlowPublication() = runBlocking {
        val queue = MotionQueue()
        val entered = CompletableDeferred<Unit>()
        val unblock = CompletableDeferred<Unit>()
        val seen = mutableListOf<Long>()
        val worker = launch {
            queue.run({ 0L }) {
                queue.applyLatest {
                    seen += it.nanos
                    entered.complete(Unit)
                    unblock.await()
                    true
                }
            }
        }
        try {
            withTimeout(3000) {
                val first = queue.offer(move(0))
                entered.await()
                val moves = (1L..1200L).map { queue.offer(move(it)) }
                val stop = queue.offer(move(1201, false))
                assertTrue(moves.all { it.isCompleted && !it.await() })
                assertFalse(first.isCompleted)
                assertFalse(queue.preview.value!!.moving)
                unblock.complete(Unit)
                assertTrue(first.await())
                assertTrue(stop.await())
                assertEquals(listOf(0L, 1201L), seen)
                assertNull(queue.preview.value)
            }
        } finally { worker.cancelAndJoin() }
    }

    @Test fun lateCompletionCannotClearNewGesture() = runBlocking {
        val queue = MotionQueue()
        val first = queue.offer(move(1, false))
        val next = move(2)
        queue.applyLatest { queue.offer(next); false }
        assertFalse(first.await())
        assertSame(next, queue.preview.value)
        assertTrue(queue.applyLatest { it === next })
        assertNull(queue.preview.value)
    }
}
