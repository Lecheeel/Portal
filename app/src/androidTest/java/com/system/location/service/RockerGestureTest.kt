package com.system.location.service

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.android.widget.RockerView
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RockerGestureTest {
    @Test fun circlingTheRimReleasesButSteadyPushLocks() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val locked = CountDownLatch(1)
        var releases = 0
        lateinit var view: RockerView
        instrumentation.runOnMainSync {
            view = RockerView(ContextThemeWrapper(instrumentation.targetContext, R.style.AppTheme))
            view.layout(0, 0, 400, 400)
            val image = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            image.recycle()
            view.listener = object : RockerView.Companion.OnMoveListener {
                override fun onAngle(angle: Double) = Unit
                override fun onFinished() { releases++ }
                override fun onLockChanged(isLocked: Boolean) { if (isLocked) locked.countDown() }
            }
        }
        var down = 0L
        fun touch(action: Int, degrees: Double) = instrumentation.runOnMainSync {
            val now = SystemClock.uptimeMillis()
            if (action == MotionEvent.ACTION_DOWN) down = now
            val radians = Math.toRadians(degrees)
            val event = MotionEvent.obtain(down, now, action, 200f + 185f * kotlin.math.sin(radians).toFloat(),
                200f - 185f * kotlin.math.cos(radians).toFloat(), 0)
            try { view.onTouchEvent(event) } finally { event.recycle() }
        }
        try {
            touch(MotionEvent.ACTION_DOWN, 0.0)
            repeat(36) {
                touch(MotionEvent.ACTION_MOVE, it * 10.0)
                SystemClock.sleep(95)
            }
            touch(MotionEvent.ACTION_UP, 0.0)
            assertEquals(1L, locked.count)
            assertEquals(1, releases)
            touch(MotionEvent.ACTION_DOWN, 359.0)
            touch(MotionEvent.ACTION_MOVE, 359.0)
            touch(MotionEvent.ACTION_MOVE, 1.0)
            assertTrue(locked.await(5, TimeUnit.SECONDS))
            touch(MotionEvent.ACTION_UP, 1.0)
            assertEquals(1, releases)
            touch(MotionEvent.ACTION_CANCEL, 1.0)
            assertEquals(2, releases)
        } finally { instrumentation.runOnMainSync { view.reset() } }
    }
}
