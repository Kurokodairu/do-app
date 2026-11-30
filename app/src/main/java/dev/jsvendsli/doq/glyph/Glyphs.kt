package dev.jsvendsli.doq.glyph

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphManager

/**
 * The Glyph lights on the back of a Nothing phone, via Nothing's Glyph Developer Kit.
 *
 * While Do? is open, the long C strip shows how far through today's list you are, and the
 * small B light blinks when you tick something off. Nothing only lets apps drive the lights
 * while they're in the foreground, so everything is switched off when you leave the app.
 *
 * On anything that isn't a supported Nothing phone (or below Android 14) every call is a no-op.
 */
object Glyphs {
    private var manager: GlyphManager? = null
    private var ready = false
    private var progress: Int? = null
    private val main = Handler(Looper.getMainLooper())

    val supported: Boolean by lazy {
        Build.VERSION.SDK_INT >= 34 && runCatching {
            Common.is20111() || Common.is22111() || Common.is23111() || Common.is23113() || Common.is24111()
        }.getOrDefault(false)
    }

    fun start(context: Context) {
        if (!supported || manager != null) return
        runCatching {
            val m = GlyphManager.getInstance(context.applicationContext)
            manager = m
            m.init(object : GlyphManager.Callback {
                override fun onServiceConnected(name: ComponentName) {
                    runCatching {
                        when {
                            Common.is20111() -> m.register(Glyph.DEVICE_20111)
                            Common.is22111() -> m.register(Glyph.DEVICE_22111)
                            Common.is23111() -> m.register(Glyph.DEVICE_23111)
                            Common.is23113() -> m.register(Glyph.DEVICE_23113)
                            Common.is24111() -> m.register(Glyph.DEVICE_24111)
                            else -> m.register()
                        }
                        m.openSession()
                        ready = true
                        progress?.let { showProgress(it) }
                    }
                }

                override fun onServiceDisconnected(name: ComponentName) {
                    ready = false
                    runCatching { m.closeSession() }
                }
            })
        }.onFailure { manager = null }
    }

    fun stop() {
        val m = manager ?: return
        runCatching { m.turnOff() }
        runCatching { m.closeSession() }
        runCatching { m.unInit() }
        manager = null
        ready = false
    }

    /** 0–100 along the C strip. */
    fun showProgress(percent: Int) {
        progress = percent.coerceIn(0, 100)
        val m = manager ?: return
        if (!ready) return
        runCatching {
            val frame = m.glyphFrameBuilder.buildChannelC().build()
            m.displayProgress(frame, progress ?: 0)
        }
    }

    /** A short blink when you tick something off, then back to the progress bar. */
    fun flash() {
        val m = manager ?: return
        if (!ready) return
        runCatching {
            val frame = m.glyphFrameBuilder.buildChannelB().buildPeriod(450).buildCycles(1).buildInterval(0).build()
            m.animate(frame)
        }
        main.postDelayed({ progress?.let { showProgress(it) } }, 700)
    }

    fun off() {
        progress = null
        val m = manager ?: return
        if (ready) runCatching { m.turnOff() }
    }
}
