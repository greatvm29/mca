package com.musicconverter.app

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Icons are drawn here (like the rest of Crate's UI) so no icon library is needed. */
enum class Glyph { PLAY, PAUSE, NEXT, PREV, SHUFFLE, REPEAT, REPEAT_ONE, LIST, SLIDERS, DISC, PLUS, CLOSE, MORE }

@Composable
fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        when (glyph) {
            Glyph.PLAY -> drawPath(triangle(w * 0.26f, h * 0.14f, w * 0.88f, h * 0.5f, w * 0.26f, h * 0.86f), color)
            Glyph.PAUSE -> {
                drawRoundRect(color, Offset(w * 0.2f, h * 0.14f), Size(w * 0.22f, h * 0.72f), CornerRadius(w * 0.05f))
                drawRoundRect(color, Offset(w * 0.58f, h * 0.14f), Size(w * 0.22f, h * 0.72f), CornerRadius(w * 0.05f))
            }
            Glyph.NEXT -> {
                drawPath(triangle(w * 0.14f, h * 0.2f, w * 0.7f, h * 0.5f, w * 0.14f, h * 0.8f), color)
                drawRoundRect(color, Offset(w * 0.76f, h * 0.2f), Size(w * 0.12f, h * 0.6f), CornerRadius(w * 0.03f))
            }
            Glyph.PREV -> {
                drawPath(triangle(w * 0.86f, h * 0.2f, w * 0.3f, h * 0.5f, w * 0.86f, h * 0.8f), color)
                drawRoundRect(color, Offset(w * 0.12f, h * 0.2f), Size(w * 0.12f, h * 0.6f), CornerRadius(w * 0.03f))
            }
            Glyph.SHUFFLE -> {
                drawLine(color, Offset(w * 0.1f, h * 0.3f), Offset(w * 0.78f, h * 0.7f), stroke.width, StrokeCap.Round)
                drawLine(color, Offset(w * 0.1f, h * 0.7f), Offset(w * 0.78f, h * 0.3f), stroke.width, StrokeCap.Round)
                drawPath(triangle(w * 0.92f, h * 0.7f, w * 0.7f, h * 0.84f, w * 0.7f, h * 0.56f), color)
                drawPath(triangle(w * 0.92f, h * 0.3f, w * 0.7f, h * 0.44f, w * 0.7f, h * 0.16f), color)
            }
            Glyph.REPEAT, Glyph.REPEAT_ONE -> {
                drawRoundRect(
                    color, Offset(w * 0.1f, h * 0.24f), Size(w * 0.8f, h * 0.52f),
                    CornerRadius(w * 0.2f), stroke
                )
                drawPath(triangle(w * 0.62f, h * 0.12f, w * 0.84f, h * 0.24f, w * 0.62f, h * 0.36f), color)
                if (glyph == Glyph.REPEAT_ONE) {
                    drawLine(color, Offset(w * 0.5f, h * 0.38f), Offset(w * 0.5f, h * 0.62f), stroke.width, StrokeCap.Round)
                }
            }
            Glyph.LIST -> for (i in 0..2) {
                val y = h * (0.26f + 0.24f * i)
                drawLine(color, Offset(w * 0.14f, y), Offset(w * 0.86f, y), stroke.width, StrokeCap.Round)
            }
            Glyph.SLIDERS -> for (i in 0..2) {
                val x = w * (0.22f + 0.28f * i)
                drawLine(color, Offset(x, h * 0.14f), Offset(x, h * 0.86f), stroke.width, StrokeCap.Round)
                drawCircle(color, w * 0.1f, Offset(x, h * (0.7f - 0.2f * i)))
            }
            Glyph.DISC -> {
                drawCircle(color, w * 0.4f, Offset(w / 2, h / 2), style = stroke)
                drawCircle(color, w * 0.1f, Offset(w / 2, h / 2))
            }
            Glyph.PLUS -> {
                drawLine(color, Offset(w * 0.5f, h * 0.18f), Offset(w * 0.5f, h * 0.82f), stroke.width, StrokeCap.Round)
                drawLine(color, Offset(w * 0.18f, h * 0.5f), Offset(w * 0.82f, h * 0.5f), stroke.width, StrokeCap.Round)
            }
            Glyph.CLOSE -> {
                drawLine(color, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.78f, h * 0.78f), stroke.width, StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), stroke.width, StrokeCap.Round)
            }
            Glyph.MORE -> for (i in 0..2) drawCircle(color, w * 0.07f, Offset(w / 2, h * (0.25f + 0.25f * i)))
        }
    }
}

private fun DrawScope.triangle(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float): Path =
    Path().apply {
        moveTo(x1, y1)
        lineTo(x2, y2)
        lineTo(x3, y3)
        close()
    }

/** A round tappable glyph button. */
@Composable
fun GlyphButton(
    glyph: Glyph,
    contentSize: Dp,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Color.Transparent,
    box: Dp = contentSize + 20.dp
) {
    Box(
        modifier = modifier
            .size(box)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        GlyphIcon(glyph, tint, Modifier.size(contentSize))
    }
}

/** Embedded cover art of a library track, or a note glyph when it has none. */
@Composable
fun TrackArt(track: Track?, size: Dp?, modifier: Modifier = Modifier, corner: Dp = 10.dp, px: Int = 256) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, track?.id) {
        value = if (track == null) null else LocalLibrary.artwork(context, track, px)
    }
    val sized = if (size != null) modifier.size(size) else modifier
    Box(
        modifier = sized
            .clip(RoundedCornerShape(corner))
            .background(Crate.SurfaceHigh),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Cover art",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text("\u266A", color = Crate.Muted, fontSize = ((size?.value ?: 120f) * 0.4f).sp)
        }
    }
}

/** Small selectable pill used for filters and presets. */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Crate.Amber else Crate.SurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (selected) Crate.Ink else Crate.Text,
            fontSize = 12.sp,
            letterSpacing = 0.5.sp
        )
    }
}
