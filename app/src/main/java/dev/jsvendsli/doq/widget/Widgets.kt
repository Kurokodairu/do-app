package dev.jsvendsli.doq.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.core.content.res.ResourcesCompat
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import dev.jsvendsli.doq.MainActivity
import dev.jsvendsli.doq.R
import dev.jsvendsli.doq.data.Store
import kotlin.math.ceil
import androidx.glance.color.ColorProvider as DayNight

object Widgets {
    suspend fun refresh(context: Context) {
        runCatching { ListWidget().updateAll(context) }
        runCatching { TimelineWidget().updateAll(context) }
        runCatching { CountWidget().updateAll(context) }
    }

    fun intent(context: Context, action: String): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

/** Colours follow the phone's light/dark mode. */
object WColors {
    val bg = DayNight(day = Color(0xFFFFFFFF), night = Color(0xFF141414))
    val ink = DayNight(day = Color(0xFF111111), night = Color(0xFFF2F2F2))
    val onInk = DayNight(day = Color(0xFFFFFFFF), night = Color(0xFF111111))
    val muted = DayNight(day = Color(0xFF5E5E5E), night = Color(0xFFA0A0A0))
    val ring = DayNight(day = Color(0xFF8A8A8A), night = Color(0xFF6E6E6E))
    val red = DayNight(day = Color(0xFFD71921), night = Color(0xFFFF4D4D))
}

val ItemIdKey = ActionParameters.Key<String>("itemId")
val StepIdKey = ActionParameters.Key<String>("stepId")

class CompleteStepAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemIdKey] ?: return
        val stepId = parameters[StepIdKey] ?: return
        val store = Store.get(context)
        val step = store.snapshot().find { it.id == id }?.steps?.find { it.id == stepId } ?: return
        if (!step.done) store.toggleStep(id, stepId)
    }
}

class CompleteAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemIdKey] ?: return
        val store = Store.get(context)
        if (store.snapshot().find { it.id == id }?.done == false) store.toggleDone(id)
    }
}

class NotTodayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemIdKey] ?: return
        Store.get(context).notToday(id)
    }
}

/** Widgets can't load custom fonts, so the dot-matrix number is drawn into a bitmap. */
fun dotoBitmap(context: Context, text: String, heightDp: Float, color: Int): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.doto)
        this.color = color
        textSize = heightDp * context.resources.displayMetrics.density
        setFontVariationSettings("'wght' 900")
    }
    val fm = paint.fontMetrics
    val w = ceil(paint.measureText(text)).toInt().coerceAtLeast(1)
    val h = ceil(fm.descent - fm.ascent).toInt().coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(bmp).drawText(text, 0f, -fm.ascent, paint)
    return bmp
}
