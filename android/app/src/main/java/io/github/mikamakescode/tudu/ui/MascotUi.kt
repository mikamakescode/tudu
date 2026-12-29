package io.github.mikamakescode.tudu.ui

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.data.Mascot
import io.github.mikamakescode.tudu.data.Pose
import kotlin.math.roundToInt

/** What the figure at the end of the page is doing; set by the open tab. */
val LocalPose = staticCompositionLocalOf { Pose.Default }

/** Room a page keeps free above its first line, for the garland. */
val Mascot.top: Dp get() = garlandDp.dp + 6.dp

/** Room a page keeps free below its last line, for the figure and the ground it stands on. */
val Mascot.bottom: Dp get() = (figureDp + bottomDp + 20).dp

/** A picture [height] pixels high with its bottom at [bottom]; repeated to the left and right from [right], or once. */
private fun DrawScope.strip(img: ImageBitmap, height: Float, bottom: Float, right: Float, repeat: Boolean, alpha: Float = 1f, dim: ColorFilter?) {
    val size = IntSize((height * img.width / img.height).roundToInt(), height.roundToInt())
    val y = (bottom - height).roundToInt()
    var x = right.roundToInt() - size.width
    if (repeat) while (x > 0) x -= size.width
    do {
        drawImage(img, dstOffset = IntOffset(x, y), dstSize = size, alpha = alpha, colorFilter = dim)
        x += size.width
    } while (repeat && x < this.size.width)
}

/**
 * The garland above the first line of a list and the figure below its last one. They scroll with the page and have
 * room of their own there ([top] and [bottom]), so nothing is ever on top of them. When the page is short the figure
 * stands at the bottom of the screen.
 */
@Composable
fun Modifier.mascotPage(mascot: Mascot, dark: Boolean, state: LazyListState): Modifier {
    val garland = ImageBitmap.imageResource(mascot.garland)
    val ground = ImageBitmap.imageResource(mascot.ground)
    val figure = ImageBitmap.imageResource(mascot.figures[LocalPose.current] ?: mascot.figures.getValue(Pose.Default))
    val lights = mascot.lights.map { ImageBitmap.imageResource(it) }
    // Android stops this by itself when animations are switched off on the phone.
    val glow = if (lights.isEmpty()) null else rememberInfiniteTransition(label = "lights")
        .animateFloat(0.15f, 1f, infiniteRepeatable(tween(3600, easing = EaseInOut), RepeatMode.Reverse), label = "lights")
    // A little darker at night.
    val dim = if (dark) ColorFilter.tint(Color(0xFFE6E6E6), BlendMode.Modulate) else null
    return drawBehind {
        val info = state.layoutInfo
        val items = info.visibleItemsInfo
        val first = items.firstOrNull() ?: return@drawBehind
        val last = items.last()
        clipRect {
            if (first.index == 0) {
                val height = mascot.garlandDp.dp.toPx()
                // Item offsets count from below the space kept free at the top.
                val bottom = height + first.offset
                if (bottom > 0) {
                    strip(garland, height, bottom, 0f, true, dim = dim)
                    lights.forEachIndexed { i, img -> strip(img, height, bottom, 0f, true, if (i == 0 && glow != null) glow.value else 1f, null) }
                }
            }
            if (last.index == info.totalItemsCount - 1) {
                val end = maxOf(size.height, mascot.top.toPx() + last.offset + last.size + mascot.bottom.toPx())
                strip(ground, mascot.groundDp.dp.toPx(), end, size.width, true, dim = dim)
                strip(figure, mascot.figureDp.dp.toPx(), end - mascot.bottomDp.dp.toPx(), size.width - mascot.rightDp.dp.toPx(), false, dim = dim)
            }
        }
    }
}
