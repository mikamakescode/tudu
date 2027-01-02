package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.data.Border
import io.github.mikamakescode.tudu.data.Glass
import io.github.mikamakescode.tudu.data.GlassEnds
import io.github.mikamakescode.tudu.data.Sewn
import kotlin.math.abs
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
fun borderTop(border: Border): Dp = border.glass?.let { glassUnit(it) * it.above } ?: (unit() * 245)

/** Room a page keeps free below its last line. */
@Composable
fun borderBottom(border: Border): Dp = border.glass?.let { glassUnit(it) * it.below } ?: (unit() * 700)

/** Extra room beside the text: the strips of glass are wider on a wide screen. */
@Composable
fun borderSide(border: Border): Dp = border.glass?.let { if (wide()) glassUnit(it) * (it.strip + 20) else it.beside.dp } ?: 0.dp

/** The top and bottom that suit this screen. They are as wide as the page, so on a wide screen the one that comes out nearest the usual size. */
@Composable
private fun ends(glass: Glass): GlassEnds {
    val width = LocalConfiguration.current.screenWidthDp
    return if (wide()) glass.ends.minBy { abs(width / it.width.toFloat() - glass.scale) } else glass.ends.first()
}

@Composable
private fun glassUnit(glass: Glass): Dp = (LocalConfiguration.current.screenWidthDp / ends(glass).width.toFloat()).dp

private fun DrawScope.piece(img: ImageBitmap, x: Float, y: Float, u: Float) = drawImage(
    img, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()), dstSize = IntSize((img.width * u).roundToInt(), (img.height * u).roundToInt()),
)

@Composable
fun Modifier.borderPage(border: Border, state: LazyListState): Modifier = when {
    border.sewn != null -> sewnPage(border.sewn, state)
    border.glass != null -> glassPage(border.glass, state)
    else -> this
}

/** Where the top of the glass ends, on the screen. The list only knows the lines in view, so once the top is out of sight it is moved along by hand. */
private class Seam : NestedScrollConnection {
    var y = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        y += consumed.y
        return Offset.Zero
    }
}

/**
 * Glass all the way round: the top above the first line, the bottom after the last one, and slim strips down the sides.
 * All of it scrolls with the page.
 */
@Composable
private fun Modifier.glassPage(glass: Glass, state: LazyListState): Modifier {
    val ends = ends(glass)
    val top = ImageBitmap.imageResource(ends.top)
    val bottom = ImageBitmap.imageResource(ends.bottom)
    val left = ImageBitmap.imageResource(glass.left)
    val right = ImageBitmap.imageResource(glass.right)
    val above = glassUnit(glass) * glass.above
    val below = glassUnit(glass) * glass.below
    val seam = remember { Seam() }
    val ground = LocalPaper.current.bg
    return nestedScroll(seam).drawWithCache {
        val u = size.width / ends.width
        val width = size.width.roundToInt()
        val topHeight = (top.height * size.width / top.width).roundToInt()
        val bottomHeight = (bottom.height * size.width / bottom.width).roundToInt()
        val stripWidth = (glass.strip * u).roundToInt()
        val stripHeight = (stripWidth * left.height / left.width.toFloat()).roundToInt()
        onDrawBehind {
            val info = state.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull() ?: return@onDrawBehind
            val last = info.visibleItemsInfo.last()
            if (first.index == 0) seam.y = (first.offset + topHeight).toFloat()
            val start = seam.y.roundToInt()
            val end = if (last.index == info.totalItemsCount - 1) {
                maxOf(size.height, above.toPx() + last.offset + last.size + below.toPx()).roundToInt() - bottomHeight
            } else {
                Int.MAX_VALUE
            }
            clipRect {
                var y = if (first.index == 0) start else start.mod(stripHeight) - stripHeight
                while (y < minOf(end, size.height.roundToInt())) {
                    drawImage(left, dstOffset = IntOffset(0, y), dstSize = IntSize(stripWidth, stripHeight))
                    drawImage(right, dstOffset = IntOffset(width - stripWidth, y), dstSize = IntSize(stripWidth, stripHeight))
                    y += stripHeight
                }
                if (first.index == 0 && start > 0) drawImage(top, dstOffset = IntOffset(0, start - topHeight), dstSize = IntSize(width, topHeight))
                if (end < size.height) {
                    // The strips end wherever they are by now, so what is left of them under the bottom goes, and lead covers the cut in glass.
                    val lead = glass.lead * u
                    val cover = if (glass.blend == 0) SolidColor(ground) else Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), end.toFloat(), end + glass.blend * u)
                    drawRect(cover, Offset(0f, end - lead), Size(stripWidth.toFloat(), size.height))
                    drawRect(cover, Offset(size.width - stripWidth, end - lead), Size(stripWidth.toFloat(), size.height))
                    drawImage(bottom, dstOffset = IntOffset(0, end), dstSize = IntSize(width, bottomHeight))
                }
            }
        }
    }
}

/**
 * The top of the border above the first line of a list, and the ground with its animals after the last one. They scroll
 * with the page and have room of their own there, so they are never behind anything to read. When the page is short the
 * ground is at the bottom of the screen.
 */
@Composable
private fun Modifier.sewnPage(border: Sewn, state: LazyListState): Modifier {
    val topLeft = ImageBitmap.imageResource(border.topLeft)
    val topRight = ImageBitmap.imageResource(border.topRight)
    val bottomLeft = ImageBitmap.imageResource(border.bottomLeft)
    val bottomRight = ImageBitmap.imageResource(border.bottomRight)
    val wide = wide()
    val between = ImageBitmap.imageResource(if (wide) border.foot else border.middle)
    val ground = if (wide) ImageBitmap.imageResource(border.ground) else null
    val unit = unit()
    val above = unit * 245
    val below = unit * 700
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
