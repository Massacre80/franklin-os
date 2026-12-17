package com.jio.franklin.settings

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.view.WindowCompat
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
)

internal interface RecentsActions {
    fun open(card: RecentCard)
    fun close(card: RecentCard)
    fun closeAll()
    fun dismiss()
}

/**
 * Recent apps: a translucent overlay over whatever is on screen, opened by a double press of Home.
 * Translucent on purpose: the app it was opened over stays visible, so its task can be captured
 * for a live preview (Android records no task snapshots on TV).
 */
class RecentsActivity : ComponentActivity(), RecentsActions {
    private val uiState = MutableStateFlow(RecentsUiState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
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
                apps.map { card(this@RecentsActivity, it) }
            }
            val initial = if (cards.size >= 2 && cards.first().app.wasVisible) 1 else 0
            uiState.value = RecentsUiState(cards = cards, initialIndex = initial)
        }
    }

    /** A second double press of Home while this is open closes it (Recents is a toggle). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_RECENT_APPS) finish()
    }

    /** Once anything covers it (an app was opened, Home was pressed), Recent apps is done. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    override fun open(card: RecentCard) {
        RecentTasks.open(this, card.app)
        finish()
    }

    override fun close(card: RecentCard) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { RecentTasks.close(card.app) }
            uiState.update { s -> s.copy(cards = s.cards?.filterNot { it.app.taskId == card.app.taskId }) }
            if (uiState.value.cards.isNullOrEmpty()) finish()
        }
    }

    override fun closeAll() {
        val cards = uiState.value.cards.orEmpty()
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { cards.forEach { RecentTasks.close(it.app) } }
            startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            finish()
        }
    }

    override fun dismiss() = finish()
}

private fun card(context: Context, app: RecentApp): RecentCard {
    val pm = context.packageManager
    val banner = runCatching { pm.getApplicationBanner(app.packageName) }.getOrNull()
        ?: runCatching { pm.getLeanbackLaunchIntentForPackage(app.packageName)?.let { pm.getActivityBanner(it) } }.getOrNull()
    val icon = runCatching { pm.getApplicationIcon(app.packageName) }.getOrNull()
    return RecentCard(
        app = app,
        preview = Previews.load(context, app.packageName)?.asImageBitmap(),
        // Up to the tile's pixel size, so a banner is never upscaled.
        banner = banner?.let { val (w, h) = previewSize(context); it.toImageBitmap(w, h) },
        icon = icon?.toImageBitmap(96, 96),
    )
}

private fun Drawable.toImageBitmap(maxW: Int, maxH: Int): ImageBitmap {
    val w = intrinsicWidth.takeIf { it > 0 } ?: maxW
    val h = intrinsicHeight.takeIf { it > 0 } ?: maxH
    val scale = minOf(1f, maxW / w.toFloat(), maxH / h.toFloat())
    val bw = (w * scale).toInt().coerceAtLeast(1)
    val bh = (h * scale).toInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    setBounds(0, 0, bw, bh)
    draw(Canvas(bitmap))
    return bitmap.asImageBitmap()
}
