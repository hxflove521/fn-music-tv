package com.fnmusic.tv.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GuardedDrawableTest {
    private val canvas = Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))

    @Test
    fun `draw failure degrades to the static frame instead of throwing`() {
        val fallback = RecordingDrawable()
        val guarded = GuardedDrawable(ExplodingDrawable(), fallback)

        guarded.draw(canvas)
        guarded.draw(canvas)

        assertEquals(1, fallback.drawCount)
    }

    @Test
    fun `draw failure without a fallback stops drawing quietly`() {
        val guarded = GuardedDrawable(ExplodingDrawable(), null)

        guarded.draw(canvas)
        guarded.draw(canvas)

        // 没有静态首帧时保持静默，不再把异常抛到渲染线程。
        assertEquals(true, guarded.isDisabled)
    }

    @Test
    fun `forwards callback and intrinsic size so animation and cropping keep working`() {
        val primary = RecordingDrawable(size = 48)
        val guarded = GuardedDrawable(primary, null)
        val callback = object : Drawable.Callback {
            override fun invalidateDrawable(who: Drawable) = Unit

            override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) = Unit

            override fun unscheduleDrawable(who: Drawable, what: Runnable) = Unit
        }

        guarded.callback = callback
        guarded.syncHostCallback()

        assertSame(callback, primary.callback)
        assertEquals(48, guarded.intrinsicWidth)
        assertEquals(48, guarded.intrinsicHeight)
    }

    private class ExplodingDrawable : Drawable() {
        override fun draw(canvas: Canvas) = throw IllegalStateException("decode failure")

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class RecordingDrawable(private val size: Int = 0) : Drawable() {
        var drawCount = 0

        override fun draw(canvas: Canvas) {
            drawCount++
        }

        override fun getIntrinsicWidth(): Int = size

        override fun getIntrinsicHeight(): Int = size

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
