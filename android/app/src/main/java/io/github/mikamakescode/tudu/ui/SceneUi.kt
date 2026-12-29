package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.data.Scene
import kotlin.math.roundToInt

/** The size of one pixel of the picture above the page (--u in frontend/src/pictures.css): it follows the width of the phone, up to a limit. */
@Composable
private fun unit(): Dp = minOf(0.45f, LocalConfiguration.current.screenWidthDp * 0.84f / 1024).dp

/** Room a page keeps free above its first line, for the moon and the branch. */
@Composable
fun sceneTop(): Dp = unit() * 355 + 6.dp

/** The same for the ground below the last line, which is a little larger. */
private val GROUND_UNIT = 0.74.dp

/** Room a page keeps free below its last line. */
val SCENE_BOTTOM: Dp = GROUND_UNIT * 210 + 12.dp

private fun DrawScope.piece(img: ImageBitmap, x: Float, y: Float, scale: Float) =
    drawImage(img, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()), dstSize = IntSize((img.width * scale).roundToInt(), (img.height * scale).roundToInt()))

/**
 * The moon and the branch above the first line of a list, and the ground below its last one, with stars around them.
 * They scroll with the page and have room of their own there, so nothing to read is ever on top of them, nor on the
 * stars. When the page is short the ground is at the bottom of the screen.
 */
@Composable
fun Modifier.scenePage(scene: Scene, sky: Color, state: LazyListState): Modifier {
    val moon = ImageBitmap.imageResource(scene.moon)
    val branch = ImageBitmap.imageResource(scene.branch)
    val ground = ImageBitmap.imageResource(scene.ground)
    val stars = ImageBitmap.imageResource(scene.stars)
    val unit = unit()
    val room = sceneTop()
    return drawWithCache {
        val u = unit.toPx()
        val g = GROUND_UNIT.toPx()
        val top = room.toPx()
        val bottom = SCENE_BOTTOM.toPx()
        val fade = 36.dp.toPx()
        val tile = ShaderBrush(ImageShader(stars, TileMode.Repeated, TileMode.Repeated).apply {
            setLocalMatrix(android.graphics.Matrix().apply { setScale(density * 0.75f, density * 0.75f) })
        })
        val clear = sky.copy(alpha = 0f)
        val down = Brush.verticalGradient(listOf(clear, sky), top - fade, top)
        val up = Brush.verticalGradient(listOf(sky, clear), 0f, fade)
        onDrawBehind {
            val info = state.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull() ?: return@onDrawBehind
            val last = info.visibleItemsInfo.last()
            clipRect {
                // Item offsets count from below the space kept free at the top.
                if (first.index == 0 && top + first.offset > 0) translate(top = first.offset.toFloat()) {
                    drawRect(tile, size = Size(size.width, top))
                    drawRect(down, size = Size(size.width, top + 1))
                    piece(moon, 0f, 30 * u, u)
                    piece(branch, size.width - branch.width * u, -40 * u, u)
                }
                if (last.index == info.totalItemsCount - 1) {
                    val end = maxOf(size.height, top + last.offset + last.size + bottom)
                    translate(top = end - bottom) {
                        drawRect(tile, size = Size(size.width, bottom))
                        drawRect(up, topLeft = Offset(0f, -1f), size = Size(size.width, bottom))
                        piece(ground, size.width - ground.width * g, bottom - ground.height * g, g)
                    }
                }
            }
        }
    }
}
