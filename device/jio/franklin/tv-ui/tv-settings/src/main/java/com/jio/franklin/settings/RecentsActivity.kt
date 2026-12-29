package com.jio.franklin.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.jio.franklin.ui.components.setFranklinContent
import com.jio.franklin.ui.theme.FranklinTvTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens this screen; TV SystemUI sends it for a double press of Home (and the Recents key). */
const val ACTION_RECENT_APPS = "com.jio.franklin.action.RECENT_APPS"

/** A card in Recent apps: the app and what its card shows (preview, else banner, else icon). */
@Immutable
data class RecentCard(
    val app: RecentApp,
    val preview: ImageBitmap?,
    val banner: ImageBitmap?,
    val icon: ImageBitmap?,
)

@Immutable
internal data class RecentsUiState(
    /** Null while the list loads. */
    val cards: List<RecentCard>? = null,
    /** Card focused first: the app before the one on screen, so OK switches back (AOSP TV recents). */
    val initialIndex: Int = 0,
    /** Set when Recent apps is closing in place: the screen fades out, then reports [RecentsActions.dismissed]. */
    val closing: Boolean = false,
)

internal interface RecentsActions {
    fun open(card: RecentCard)
    fun close(card: RecentCard)
    fun closeAll()

    /** Close Recent apps with its fade-out (Back, nothing left to show). */
    fun dismiss()

    /** The fade-out has finished. */
    fun dismissed()
}

/**
 * Recent apps: a translucent overlay over whatever is on screen, opened by a double press of Home.
 * Translucent on purpose: the app it was opened over stays visible, so its task can be captured
 * for a live preview (Android records no task snapshots on TV).
 */
class RecentsActivity : ComponentActivity(), RecentsActions {
    private val uiState = MutableStateFlow(RecentsUiState())
    private val closingTaskIds = HashSet<Int>()
    private var closingAll = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        load()
        setFranklinContent {
            FranklinTvTheme {
                val state by uiState.collectAsStateWithLifecycle()
                RecentsScreen(state = state, actions = this)
            }
        }
    }

    private fun load() {
        lifecycleScope.launch {
            val cards = withContext(Dispatchers.IO) {
                val apps = RecentTasks.load(this@RecentsActivity)
                // Capture the app we opened over while it is still visible behind us.
                apps.firstOrNull { it.wasVisible }?.let { RecentTasks.captureVisible(this@RecentsActivity, it) }
                Previews.pruneUninstalled(this@RecentsActivity, apps.map { it.packageName }.toSet())
                apps.map { card(this@RecentsActivity, it) }
            }
            val initial = if (cards.size >= 2 && cards.first().app.wasVisible) 1 else 0
            uiState.update { it.copy(cards = cards, initialIndex = initial) }
        }
    }

    /** A second double press of Home while this is open closes it (Recents is a toggle). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_RECENT_APPS) dismiss()
    }

    /**
     * Fades the screen out, then finishes. The fade runs on the frame clock, so when the window
     * is not on screen to draw it (stopped) this finishes straight away instead.
     */
    override fun dismiss() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            finish()
            return
        }
        uiState.update { it.copy(closing = true) }
    }

    override fun dismissed() {
        finish()
    }

    /** Once anything covers it (an app was opened, Home was pressed), Recent apps is done. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    override fun open(card: RecentCard) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { RecentTasks.open(this@RecentsActivity, card.app) }
            finish()
        }
    }

    override fun close(card: RecentCard) {
        if (!closingTaskIds.add(card.app.taskId)) return
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    RecentTasks.close(card.app)
                    Previews.forget(this@RecentsActivity, card.app.packageName)
                }
                uiState.update { s -> s.copy(cards = s.cards?.filterNot { it.app.taskId == card.app.taskId }) }
                if (uiState.value.cards.isNullOrEmpty()) dismiss()
            } finally {
                closingTaskIds.remove(card.app.taskId)
            }
        }
    }

    override fun closeAll() {
        if (closingAll) return
        val cards = uiState.value.cards.orEmpty()
        if (cards.isEmpty()) {
            dismiss()
            return
        }
        closingAll = true
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                cards.forEach {
                    RecentTasks.close(it.app)
                    Previews.forget(this@RecentsActivity, it.app.packageName)
                }
            }
            runCatching {
                startActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            finish()
        }
    }
}

private fun card(context: Context, app: RecentApp): RecentCard {
    val pm = context.packageManager
    val preview = Previews.load(context, app.packageName)?.asImageBitmap()
    // Skip decoding 768x432 ARGB_8888 banner (~1.3 MB) when a live screenshot preview already exists.
    val banner = if (preview == null) {
        val drawable = runCatching { pm.getApplicationBanner(app.packageName) }.getOrNull()
            ?: runCatching { pm.getLeanbackLaunchIntentForPackage(app.packageName)?.let { pm.getActivityBanner(it) } }.getOrNull()
        drawable?.let {
            val (w, h) = previewSize(context)
            it.toImageBitmap(w, h)
        }
    } else {
        null
    }
    val icon = runCatching { pm.getApplicationIcon(app.packageName) }.getOrNull()
    return RecentCard(
        app = app,
        preview = preview,
        banner = banner,
        icon = icon?.toImageBitmap(64, 64),
    )
}

private fun Drawable.toImageBitmap(maxW: Int, maxH: Int): ImageBitmap {
    val copy = mutate()
    val w = copy.intrinsicWidth.takeIf { it > 0 } ?: maxW
    val h = copy.intrinsicHeight.takeIf { it > 0 } ?: maxH
    val scale = minOf(1f, maxW / w.toFloat(), maxH / h.toFloat())
    val bw = (w * scale).toInt().coerceAtLeast(1)
    val bh = (h * scale).toInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    copy.setBounds(0, 0, bw, bh)
    copy.draw(Canvas(bitmap))
    return bitmap.asImageBitmap()
}
