package dev.jsvendsli.doq

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jsvendsli.doq.glyph.Glyphs
import dev.jsvendsli.doq.notify.Midnight
import dev.jsvendsli.doq.notify.Notifications
import dev.jsvendsli.doq.notify.Nudge
import dev.jsvendsli.doq.ui.AppViewModel
import dev.jsvendsli.doq.ui.DoTheme
import dev.jsvendsli.doq.ui.LaunchRequest
import dev.jsvendsli.doq.ui.LocalDo
import dev.jsvendsli.doq.ui.MainScreen
import dev.jsvendsli.doq.ui.Tab

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private var request by mutableStateOf<LaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge from the very first frame; the effect below only adjusts the icon colours.
        enableEdgeToEdge()
        if (savedInstanceState == null) request = requestFrom(intent)

        Notifications.ensureChannels(this)
        Nudge.schedule(this)
        Midnight.schedule(this)

        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            DoTheme(settings.theme) {
                val c = LocalDo.current
                // Status/nav bar icons follow the app's theme, not just the system's.
                DisposableEffect(c.dark) {
                    val style = if (c.dark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    onDispose {}
                }
                MainScreen(vm, request) { request = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        request = requestFrom(intent)
    }

    override fun onStart() {
        super.onStart()
        if (vm.settings.value.glyphOn) Glyphs.start(this)
    }

    override fun onStop() {
        Glyphs.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshDay()
    }

    private fun requestFrom(intent: Intent?): LaunchRequest? = when (intent?.action) {
        Intent.ACTION_SEND -> intent?.let { sharedText(it) }
        ACTION_ADD_SMALL -> LaunchRequest.Add(Tab.LIST)
        ACTION_ADD_BIG -> LaunchRequest.Add(Tab.TIMELINE)
        ACTION_OPEN_LIST -> LaunchRequest.Open(Tab.LIST)
        ACTION_OPEN_TIMELINE -> LaunchRequest.Open(Tab.TIMELINE)
        else -> null
    }

    /** Shared text: a link with a page title becomes "title" with the link as its note. */
    private fun sharedText(intent: Intent): LaunchRequest? {
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        if (text.isEmpty() && subject.isEmpty()) return null
        val isLink = text.startsWith("http://") || text.startsWith("https://")
        return when {
            isLink && subject.isNotEmpty() -> LaunchRequest.AddText(subject, text)
            isLink -> LaunchRequest.AddText("", text)
            subject.isNotEmpty() && text.isNotEmpty() -> LaunchRequest.AddText(subject, text)
            else -> LaunchRequest.AddText(text.ifEmpty { subject }, "")
        }
    }

    companion object {
        const val ACTION_ADD_SMALL = "dev.jsvendsli.doq.ADD_SMALL"
        const val ACTION_ADD_BIG = "dev.jsvendsli.doq.ADD_BIG"
        const val ACTION_OPEN_LIST = "dev.jsvendsli.doq.OPEN_LIST"
        const val ACTION_OPEN_TIMELINE = "dev.jsvendsli.doq.OPEN_TIMELINE"
    }
}
