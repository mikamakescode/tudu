package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.data.Border
import kotlin.math.roundToInt

/** From this width on, the two halves of the border move apart instead of growing. */
private const val WIDE = 720

@Composable
private fun wide() = LocalConfiguration.current.screenWidthDp > WIDE

/** The size of one pixel of the picture (--b on the web). */
@Composable
private fun unit(): Dp = if (wide()) 0.6.dp else (LocalConfiguration.current.screenWidthDp / 1006f).dp

/** Room a page keeps free above its first line. */
@Composable
fun borderTop(): Dp = unit() * 245

/** Room a page keeps free below its last line. */
@Composable
fun borderBottom(): Dp = unit() * 700

private fun DrawScope.piece(img: ImageBitmap, x: Float, y: Float, u: Float) = drawImage(
    img, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()), dstSize = IntSize((img.width * u).roundToInt(), (img.height * u).roundToInt()),
)

/**
 * The top of the border above the first line of a list, and the ground with its animals after the last one. They scroll
 * with the page and have room of their own there, so they are never behind anything to read. When the page is short the
 * ground is at the bottom of the screen.
 */
@Composable
fun Modifier.borderPage(border: Border, state: LazyListState): Modifier {
    val topLeft = ImageBitmap.imageResource(border.topLeft)
    val topRight = ImageBitmap.imageResource(border.topRight)
    val bottomLeft = ImageBitmap.imageResource(border.bottomLeft)
    val bottomRight = ImageBitmap.imageResource(border.bottomRight)
    val wide = wide()
    val between = ImageBitmap.imageResource(if (wide) border.foot else border.middle)
    val ground = if (wide) ImageBitmap.imageResource(border.ground) else null
    val unit = unit()
    val above = borderTop()
    val below = borderBottom()
    return drawWithCache {
        val u = unit.toPx()
        val top = above.toPx()
        val bottom = below.toPx()
        onDrawBehind {
            val info = state.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull() ?: return@onDrawBehind
            val last = info.visibleItemsInfo.last()
            fun left(img: ImageBitmap, y: Float) = piece(img, 0f, y, u)
            fun right(img: ImageBitmap, y: Float) = piece(img, size.width - img.width * u, y, u)
            clipRect {
                // Item offsets count from below the space kept free at the top.
                if (first.index == 0 && top + first.offset > 0) {
                    left(topLeft, first.offset.toFloat())
                    right(topRight, first.offset.toFloat())
                }
                if (last.index == info.totalItemsCount - 1) {
                    val end = maxOf(size.height, top + last.offset + last.size + bottom)
                    if (ground != null) {
                        var x = 0f
                        while (x < size.width) {
                            piece(ground, x, end - ground.height * u, u)
                            x += (ground.width * u).roundToInt()
                        }
                        piece(between, (size.width - between.width * u) / 2, end - between.height * u, u)
                    } else {
                        right(between, end - between.height * u)
                    }
                    left(bottomLeft, end - bottomLeft.height * u)
                    right(bottomRight, end - bottomRight.height * u)
                }
            }
        }
    }
}
