package mihon.feature.openanimation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Plays the cover of an entry growing to fill the screen and then turning away like a page, when the entry is
 * opened right after its cover was tapped.
 */
@Stable
class OpenAnimationState {

    private class Tap(val data: Any?, val bounds: Rect, val at: Instant)

    class Playing(val data: Any?, val bounds: Rect)

    private var lastTap: Tap? = null

    var playing by mutableStateOf<Playing?>(null)
        private set

    fun onCoverTapped(data: Any?, bounds: Rect) {
        lastTap = Tap(data, bounds, Clock.System.now())
    }

    /** Plays the animation when an entry opens soon after a cover tap; a tap that opened nothing is forgotten. */
    fun onScreenChanged(isEntryOpened: Boolean) {
        val tap = lastTap ?: return
        lastTap = null
        if (isEntryOpened && Clock.System.now() - tap.at < MAX_TAP_AGE) {
            playing = Playing(tap.data, tap.bounds)
        }
    }

    fun finish() {
        playing = null
    }

    private companion object {
        val MAX_TAP_AGE = 1.seconds
    }
}

/** Null where the animation isn't set up, as in previews. */
val LocalOpenAnimationState = staticCompositionLocalOf<OpenAnimationState?> { null }

/** Remembers where a cover is, so a tap on it can start the animation from there. */
@Stable
class OpenAnimationSource(private val state: OpenAnimationState?, private val data: Any?) {

    private var coordinates: LayoutCoordinates? = null

    val modifier: Modifier = if (state == null) Modifier else Modifier.onPlaced { coordinates = it }

    fun onTap() {
        val placedCoordinates = coordinates?.takeIf { it.isAttached } ?: return
        state?.onCoverTapped(data, placedCoordinates.boundsInWindow())
    }
}

@Composable
fun rememberOpenAnimationSource(data: Any?): OpenAnimationSource {
    val state = LocalOpenAnimationState.current
    return remember(state, data) { OpenAnimationSource(state, data) }
}

@Composable
fun OpenAnimationOverlay(state: OpenAnimationState) {
    val playing = state.playing ?: return
    key(playing) {
        val grow = remember { Animatable(0f) }
        val turn = remember { Animatable(0f) }
        var overlayBounds by remember { mutableStateOf<Rect?>(null) }

        LaunchedEffect(Unit) {
            grow.animateTo(1f, tween(durationMillis = GROW_MILLIS, easing = FastOutSlowInEasing))
            turn.animateTo(1f, tween(durationMillis = TURN_MILLIS, easing = FastOutLinearInEasing))
            state.finish()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPlaced { overlayBounds = it.boundsInWindow() },
        ) {
            val bounds = overlayBounds ?: return@Box
            val fullScreen = Rect(Offset.Zero, bounds.size)
            val start = playing.bounds.translate(-bounds.topLeft)
            val progress = grow.value
            val left = lerp(start.left, fullScreen.left, progress)
            val top = lerp(start.top, fullScreen.top, progress)
            val width = lerp(start.width, fullScreen.width, progress)
            val height = lerp(start.height, fullScreen.height, progress)
            val density = LocalDensity.current

            Box(
                modifier = Modifier
                    .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                    .size(with(density) { width.toDp() }, with(density) { height.toDp() })
                    .graphicsLayer {
                        // Hinged on the left edge, the right edge swings away to the left like a turned page
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        rotationY = MAX_TURN_DEGREES * turn.value
                        cameraDistance = CAMERA_DISTANCE * this.density
                    },
            ) {
                AsyncImage(
                    model = playing.data,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                // The page darkens as it turns away from the light
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = MAX_SHADE * turn.value)),
                )
            }
        }
    }
}

private const val GROW_MILLIS = 350
private const val TURN_MILLIS = 550
private const val MAX_TURN_DEGREES = 90f
private const val CAMERA_DISTANCE = 24f
private const val MAX_SHADE = 0.5f
