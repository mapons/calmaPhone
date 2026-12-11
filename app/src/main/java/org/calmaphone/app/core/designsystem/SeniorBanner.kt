package org.calmaphone.app.core.designsystem

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.tts.SeniorTtsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Visual styles for [SeniorBanner].
 */
enum class SeniorBannerStyle(
    val backgroundColor: Color,
    val borderColor: Color,
    val defaultIcon: ImageVector
) {
    Info(
        backgroundColor = Color(0xFF1E3A8A),
        borderColor = Color(0xFF3B82F6),
        defaultIcon = Icons.Default.Info
    ),
    Success(
        backgroundColor = Color(0xFF065F46),
        borderColor = Color(0xFF10B981),
        defaultIcon = Icons.Default.CheckCircle
    ),
    Warning(
        backgroundColor = Color(0xFF92400E),
        borderColor = Color(0xFFF59E0B),
        defaultIcon = Icons.Default.Warning
    ),
    Error(
        backgroundColor = Color(0xFF991B1B),
        borderColor = Color(0xFFEF4444),
        defaultIcon = Icons.Default.Error
    )
}

object SeniorBannerDuration {
    const val SHORT = 4000L
    const val DEFAULT = 5500L
    const val LONG = 7000L
}

/**
 * Where a banner appears. Top by default; a hint about a control near the top of the screen goes
 * to the bottom so it never covers that control (T-214, P-07).
 */
enum class SeniorBannerPlacement { Top, Bottom }

data class SeniorBannerMessage(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val icon: ImageVector? = null,
    val durationMillis: Long = SeniorBannerDuration.DEFAULT,
    val style: SeniorBannerStyle = SeniorBannerStyle.Info,
    val placement: SeniorBannerPlacement = SeniorBannerPlacement.Top
)

/**
 * Event bus for posting banner messages from any context or ViewModel (S-17, T-204).
 */
object SeniorBannerBus {
    @Volatile
    var lastPostedMessage: SeniorBannerMessage? = null
        internal set

    private val _events = MutableSharedFlow<SeniorBannerMessage>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: SharedFlow<SeniorBannerMessage> = _events.asSharedFlow()

    fun post(message: SeniorBannerMessage) {
        lastPostedMessage = message
        _events.tryEmit(message)
    }

    fun post(
        text: String,
        icon: ImageVector? = null,
        durationMillis: Long = SeniorBannerDuration.DEFAULT,
        style: SeniorBannerStyle = SeniorBannerStyle.Info,
        placement: SeniorBannerPlacement = SeniorBannerPlacement.Top
    ) {
        post(
            SeniorBannerMessage(
                message = text,
                icon = icon,
                durationMillis = durationMillis,
                style = style,
                placement = placement
            )
        )
    }

    @androidx.annotation.VisibleForTesting
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun resetForTesting() {
        lastPostedMessage = null
        _events.resetReplayCache()
    }
}

/**
 * Context extension providing toast-like ergonomics to trigger senior banners.
 */
fun Context.showSeniorBanner(
    message: String,
    icon: ImageVector? = null,
    durationMillis: Long = SeniorBannerDuration.DEFAULT,
    style: SeniorBannerStyle = SeniorBannerStyle.Info,
    placement: SeniorBannerPlacement = SeniorBannerPlacement.Top
) {
    SeniorBannerBus.post(
        text = message,
        icon = icon,
        durationMillis = durationMillis,
        style = style,
        placement = placement
    )
}

fun Context.showSeniorBanner(
    @StringRes messageRes: Int,
    icon: ImageVector? = null,
    durationMillis: Long = SeniorBannerDuration.DEFAULT,
    style: SeniorBannerStyle = SeniorBannerStyle.Info,
    placement: SeniorBannerPlacement = SeniorBannerPlacement.Top
) {
    showSeniorBanner(getString(messageRes), icon, durationMillis, style, placement)
}

/**
 * Controller and state manager for [SeniorBannerHost].
 */
class SeniorBannerHostState(
    private val ttsManager: SeniorTtsManager? = null,
    private val isTtsEnabled: () -> Boolean = { false }
) {
    var currentBanner by mutableStateOf<SeniorBannerMessage?>(null)
        internal set

    private val queue = ArrayDeque<SeniorBannerMessage>()
    private val queueLock = Any()
    private var processingJob: Job? = null

    fun showBanner(
        message: String,
        icon: ImageVector? = null,
        durationMillis: Long = SeniorBannerDuration.DEFAULT,
        style: SeniorBannerStyle = SeniorBannerStyle.Info,
        scope: CoroutineScope
    ) {
        enqueue(
            SeniorBannerMessage(
                message = message,
                icon = icon,
                durationMillis = durationMillis,
                style = style
            ),
            scope
        )
    }

    fun enqueue(message: SeniorBannerMessage, scope: CoroutineScope) {
        synchronized(queueLock) {
            queue.addLast(message)
        }
        if (processingJob == null || processingJob?.isActive != true) {
            processingJob = scope.launch {
                processQueue()
            }
        }
    }

    fun dismissCurrent() {
        currentBanner = null
    }

    @Suppress("TooGenericExceptionCaught")
    internal suspend fun processQueue() {
        while (true) {
            val next = synchronized(queueLock) {
                if (queue.isEmpty()) null else queue.removeFirst()
            } ?: break

            currentBanner = next

            // TTS hook (S-17): speak banner text when caregiver enabled TTS auto-read
            if (isTtsEnabled()) {
                try {
                    ttsManager?.speak(next.message)
                } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.w("SeniorBanner", "Failed to speak banner message", e)
                }
            }

            var remaining = next.durationMillis
            while (currentBanner == next && remaining > 0L) {
                val step = minOf(remaining, 100L)
                delay(step)
                remaining -= step
            }
            if (currentBanner == next) {
                currentBanner = null
            }
            delay(150L)
        }
        processingJob = null
    }
}

val LocalSeniorBannerHost = staticCompositionLocalOf {
    SeniorBannerHostState()
}

/**
 * Senior Banner Host composable laid over senior routes (S-17, T-204).
 *
 * Give it the whole screen ([modifier] filling the parent) with the system bar insets as
 * [topPadding] and [bottomPadding]: each banner is aligned to the edge its
 * [SeniorBannerMessage.placement] names. The empty area has no input handling, so touches reach
 * the screen underneath.
 */
@Composable
fun SeniorBannerHost(
    state: SeniorBannerHostState,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp
) {
    val coroutineScope = rememberCoroutineScope()

    // Collect messages from the SeniorBannerBus
    LaunchedEffect(state) {
        SeniorBannerBus.events.collect { message ->
            state.enqueue(message, coroutineScope)
        }
    }

    val current = state.currentBanner
    val atBottom = current?.placement == SeniorBannerPlacement.Bottom
    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = current != null,
            enter = slideInVertically(initialOffsetY = { if (atBottom) it else -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { if (atBottom) it else -it }) + fadeOut(),
            modifier = if (atBottom) {
                Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding)
            } else {
                Modifier.align(Alignment.TopCenter).padding(top = topPadding)
            }
        ) {
            if (current != null) {
                SeniorBannerCard(
                    message = current,
                    onDismiss = { state.dismissCurrent() }
                )
            }
        }
    }
}

/**
 * High-contrast senior banner card with >= 20sp text, icon, and tap-to-dismiss.
 */
@Composable
fun SeniorBannerCard(
    message: SeniorBannerMessage,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayIcon = message.icon ?: message.style.defaultIcon

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("senior_banner_card")
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .border(2.dp, message.style.borderColor, RoundedCornerShape(18.dp))
            .clickable(onClick = onDismiss)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
        shape = RoundedCornerShape(18.dp),
        color = message.style.backgroundColor,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Icon(
                imageVector = displayIcon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(32.dp)
            )

            Spacer(modifier = Modifier.width(14.dp))

            Text(
                text = message.message,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 26.sp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
