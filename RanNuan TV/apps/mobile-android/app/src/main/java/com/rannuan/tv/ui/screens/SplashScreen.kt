package com.rannuan.tv.ui.screens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.rannuan.tv.R
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val RuntimeMs = 3750
private val cameraEase = CubicBezierEasing(.44f, 0f, .38f, 1f)
private val roomColor = Color(0xFF101014)
private val paper = Color(0xFFF4EADA)
private fun beat(time: Float, start: Int, length: Int): Float =
    cameraEase.transform(((time - start) / length).coerceIn(0f, 1f))

/** Same aperture for the auditorium and the live page. In portrait it opens vertically
 * as the camera approaches, so the content inside always keeps its native proportions. */
private fun Size.screenAt(time: Float): Rect {
    val progress = beat(time, 1480, 2160)
    val portrait = height > width
    val w = width * lerp(if (portrait) .82f else .52f, 1f, progress)
    val h = lerp(min(height * .52f, w / 1.72f), height, progress)
    val cx = width * lerp(if (portrait) .54f else .59f, .5f, progress)
    val cy = height * lerp(if (portrait) .37f else .40f, .5f, progress)
    return Rect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2)
}

@Composable
fun SplashScreen(content: @Composable (playing: Boolean) -> Unit) {
    var playing by rememberSaveable { mutableStateOf(true) }
    var still by remember { mutableStateOf(false) }
    val clock = remember { mutableFloatStateOf(0f) }
    val preparePage by remember { derivedStateOf { clock.floatValue >= 1200f } }
    LaunchedEffect(playing) {
        if (playing) {
            val motion = coroutineContext[MotionDurationScale]
            still = motion?.scaleFactor == 0f
            if (still) delay(200)
            else {
                var previous = withFrameNanos { it }
                while (clock.floatValue < RuntimeMs) {
                    val now = withFrameNanos { it }
                    val speed = motion?.scaleFactor ?: 1f
                    if (speed == 0f) break
                    // A slow first composition or a background/resume gap must not skip the reveal.
                    clock.floatValue += ((now - previous) / 1_000_000f).coerceAtMost(64f) / speed
                    previous = now
                }
            }
            playing = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        val projection = if (playing) Modifier.clearAndSetSemantics {}.graphicsLayer {
            val screen = size.screenAt(clock.floatValue)
            scaleX = screen.width / size.width
            scaleY = scaleX
            translationX = screen.center.x - size.width / 2
            translationY = screen.center.y - size.height / 2
        } else Modifier
        if (preparePage || !playing || still) {
            Box(Modifier.fillMaxSize().then(projection)) { content(playing) }
        }
        if (playing) CinemaScene({ clock.floatValue }, still)
    }
}

@Composable
private fun CinemaScene(time: () -> Float, still: Boolean) {
    val dog = ImageBitmap.imageResource(R.drawable.splash_ranran)
    val logo = ImageBitmap.imageResource(R.drawable.thumb_logo)
    val measurer = rememberTextMeasurer()
    val name = remember {
        buildAnnotatedString {
            append("冉暖")
            withStyle(SpanStyle(fontSize = 15.sp)) { append(" TV") }
        }
    }
    val title = measurer.measure(name, style = TextStyle(color = paper, fontSize = 25.sp, fontWeight = FontWeight.SemiBold))
    val room = remember { Brush.verticalGradient(listOf(Color(0xFF18181D), Color(0xFF302A29), roomColor)) }
    val cloth = remember { Brush.verticalGradient(listOf(Color(0xFF66574C), Color(0xFF403934))) }
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = "冉冉熊看着冉暖TV的银幕亮起" }
        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
    ) {
        val t = time()
        val screen = if (still) Rect(Offset.Zero, size) else size.screenAt(t)
        val light = 1f - beat(t, 1720, 1080)
        val ink = beat(t, 680, 520) * (1f - beat(t, 1620, 600))
        val rise = beat(t, 220, 940)
        val top = if (still) 0f else lerp(screen.bottom - 1f, screen.top, rise)

        if (still) drawRect(roomColor) else {
            clipRect(screen.left, screen.top, screen.right, screen.bottom, ClipOp.Difference) {
                drawRect(room)
                drawRect(roomColor, Offset(0f, size.height * .72f), size)
            }
        }
        clipRect(screen.left, screen.top, screen.right, screen.bottom) {
            if (!still) {
                drawRect(Color(0xFF282427), alpha = 1f - beat(t, 1430, 320))
                drawRect(cloth, Offset(screen.left, top), screen.size, alpha = light)
                drawLine(paper.copy(alpha = light * .68f), Offset(screen.left, top), Offset(screen.right, top), strokeWidth = 2f)
            }
            val opacity = if (still) 1f else ink
            if (opacity > 0f) {
                val center = Offset(screen.center.x, top + screen.height / 2)
                val logoH = title.size.height * 1.48f
                val logoW = logoH * logo.width / logo.height
                val gap = logoW * .25f
                val groupWidth = logoW + gap + title.size.width
                val left = center.x - groupWidth / 2
                val initialWidth = size.screenAt(0f).width
                val brandScale = min(initialWidth * .76f / groupWidth, 1.5f) * (if (still) 1f else screen.width / initialWidth)
                scale(brandScale, center) {
                    drawImage(logo, dstOffset = IntOffset(left.roundToInt(), (center.y - logoH / 2).roundToInt()),
                        dstSize = IntSize(logoW.roundToInt(), logoH.roundToInt()), alpha = opacity)
                    drawText(title, topLeft = Offset(left + logoW + gap, center.y - title.size.height / 2f), alpha = opacity)
                }
            }
        }

        if (!still && t < 3190f) {
            val near = beat(t, 1480, 1710)
            val width = min(size.width * (if (size.height > size.width) .49f else .24f), size.height * .39f)
            val height = width * dog.height / (dog.width / 4)
            val left = size.width * .07f
            val topDog = size.height * .88f - height
            val frame = ((t - 230f) / (530f / 3)).toInt().coerceIn(0, 3)
            scale(1f + 2.8f * near, size.screenAt(0f).center) {
                drawImage(dog, srcOffset = IntOffset(frame * (dog.width / 4), 0), srcSize = IntSize(dog.width / 4, dog.height),
                    dstOffset = IntOffset(left.roundToInt(), topDog.roundToInt()), dstSize = IntSize(width.roundToInt(), height.roundToInt()),
                    alpha = .48f + .5f * beat(t, 220, 740))
                drawRoundRect(Color(0xFF292427), Offset(left - width * .12f, topDog + height * .78f),
                    Size(width * 1.24f, height * 2), CornerRadius(width * .18f))
            }
        }
    }
}
