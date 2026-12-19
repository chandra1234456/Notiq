package com.chandra.notiq.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter

/** Same stroke icon set as the design prototype (24x24, 1.9 stroke), parsed from SVG path data. */
private fun circ(cx: Float, cy: Float, r: Float) = "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"
private fun rr(x: Float, y: Float, w: Float, h: Float, r: Float) =
    "M${x + r},$y H${x + w - r} a$r,$r 0 0 1 $r,$r V${y + h - r} a$r,$r 0 0 1 ${-r},$r H${x + r} a$r,$r 0 0 1 ${-r},${-r} V${y + r} a$r,$r 0 0 1 $r,${-r} z"

private val PATHS: Map<String, String> = mapOf(
    "home" to "M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z",
    "upload" to "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M17 8l-5-5-5 5M12 3v12",
    "note" to "M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z M14 3v6h6M8 13h8M8 17h5",
    "check" to "M20 6L9 17l-5-5",
    "checksq" to rr(3f, 3f, 18f, 18f, 5f) + " M8 12l3 3 5-6",
    "mic" to rr(9f, 2f, 6f, 12f, 3f) + " M5 11a7 7 0 0 0 14 0M12 18v4",
    "scan" to "M4 8V6a2 2 0 0 1 2-2h2M16 4h2a2 2 0 0 1 2 2v2M20 16v2a2 2 0 0 1-2 2h-2M8 20H6a2 2 0 0 1-2-2v-2M4 12h16",
    "star" to "M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z",
    "pin" to "M12 17v5M9 3h6l-1 7 3 3v2H7v-2l3-3z",
    "trash" to "M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3",
    "folder" to "M3 6a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
    "tag" to "M3 12V4h8l10 10-8 8z " + circ(7.5f, 8.5f, 1f),
    "search" to circ(11f, 11f, 7f) + " M21 21l-4.3-4.3",
    "grid" to rr(3f, 3f, 7f, 7f, 2f) + rr(14f, 3f, 7f, 7f, 2f) + rr(3f, 14f, 7f, 7f, 2f) + rr(14f, 14f, 7f, 7f, 2f),
    "list" to "M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01",
    "palette" to "M12 3a9 9 0 1 0 0 18c1.2 0 2-.8 2-1.8 0-1-.7-1.4-.7-2.3 0-.9.8-1.6 1.8-1.6H17a4 4 0 0 0 4-4c0-4.4-4-8.3-9-8.3z " + circ(7.5f, 11f, 1f) + circ(10.5f, 7f, 1f) + circ(15.5f, 7.5f, 1f),
    "copy" to rr(9f, 9f, 11f, 11f, 2f) + " M5 15V6a2 2 0 0 1 2-2h9",
    "x" to "M18 6L6 18M6 6l12 12",
    "plus" to "M12 5v14M5 12h14",
    "bell" to "M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4",
    "cal" to rr(3f, 5f, 18f, 16f, 3f) + " M3 10h18M8 3v4M16 3v4",
    "clip" to "M21 11l-9 9a5 5 0 0 1-7-7l9-9a3.5 3.5 0 0 1 5 5l-9 9a2 2 0 0 1-3-3l8-8",
    "image" to rr(3f, 4f, 18f, 16f, 3f) + circ(9f, 10f, 2f) + " M21 16l-5-5-9 9",
    "moon" to "M20 14A8 8 0 0 1 10 4a8 8 0 1 0 10 10z",
    "sun" to circ(12f, 12f, 4f) + " M12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.5 1.5M17.5 17.5L19 19M5 19l1.5-1.5M17.5 6.5L19 5",
    "auto" to circ(12f, 12f, 9f) + " M12 3v18",
    "restore" to "M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5",
    "download" to "M12 3v12M7 10l5 5 5-5M4 21h16",
    "share" to "M12 3v12M7 8l5-5 5 5M5 14v6h14v-6",
    "sparkle" to "M12 3l2 6 6 2-6 2-2 6-2-6-6-2 6-2z",
    "flame" to "M12 22a7 7 0 0 0 7-7c0-4-3-6-4-10-3 2-4 5-4 7-2-1-3-3-3-5-2 2-3 4-3 8a7 7 0 0 0 7 7z",
    "stop" to rr(5f, 5f, 14f, 14f, 3f),
    "more" to circ(5f, 12f, 1.5f) + circ(12f, 12f, 1.5f) + circ(19f, 12f, 1.5f),
    "back" to "M15 5l-7 7 7 7",
    "chev" to "M9 5l7 7-7 7",
    "ocr" to "M4 7V5h16v2M9 19h6M12 5v14",
    "clock" to circ(12f, 12f, 9f) + " M12 7v5l3 2",
    "camera" to "M4 8h3l2-3h6l2 3h3v11H4z " + circ(12f, 13f, 3.5f),
    "file" to "M14 3H6a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V9z M14 3v6h6",
    "layers" to "M12 3l9 5-9 5-9-5z M3 13l9 5 9-5",
    "send" to "M4 12l16-8-6 16-3-7z",
    "sliders" to "M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M20 18h0 " + circ(16f, 6f, 2f) + circ(10f, 12f, 2f) + circ(18f, 18f, 2f),
    "play" to "M7 4l13 8-13 8z",
    "pause" to "M8 4v16M16 4v16",
)

private val cache = HashMap<String, ImageVector>()

fun nicon(name: String): ImageVector = cache.getOrPut(name) {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString(PATHS[name] ?: "M0 0").toNodes(),
        stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()
}

@Composable
fun NIcon(name: String, size: Dp = 20.dp, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    Image(rememberVectorPainter(nicon(name)), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}
