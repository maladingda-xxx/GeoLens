package com.example.geolens.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Original 24-unit line icons. Interactive labels belong to the parent control. */
enum class Mark(val path: String) {
    Locate("M2 11L22 2 14 22 11 14Z"),
    Down("M5 9l7 7 7 -7"),
    Explore("M12 2a10 10 0 1 1 0 20a10 10 0 1 1 0 -20 M16.5 7.5l-3 6 -6 3 3 -6z"),
    Map("M2 5l7 -3 6 3 7 -3v17l-7 3 -6 -3 -7 3z M9 2v17 M15 5v17"),
    Camera("M3 6h4l2 -3h6l2 3h4q1 0 1 2v10q0 2 -2 2H4q-2 0 -2 -2V8q0 -2 1 -2z M12 9a4 4 0 1 1 0 8a4 4 0 1 1 0 -8"),
    Book("M12 6Q8 3 2 4v15q6 -1 10 2q4 -3 10 -2V4q-6 -1 -10 2v15"),
    User("M12 3a4 4 0 1 1 0 8a4 4 0 1 1 0 -8 M4 21a8 7 0 0 1 16 0z"),
    Hill("M1 17l5 -6 2 2 M6 15l6 -8 5 7 M15 14l3 -3 5 6"),
    Leaf("M4 20L16 8 M6 18C0 8 9 4 21 3C21 14 18 22 6 18Z M11 13v-4"),
    Gallery("M4 3h16q1 0 1 2v14q0 2 -2 2H5q-2 0 -2 -2V5q0 -2 1 -2z M3 17l6 -6 5 5 3 -3 4 4 M16 7a1.5 1.5 0 1 1 0 3a1.5 1.5 0 1 1 0 -3"),
    Next("M9 5l7 7 -7 7"),
    Back("M20 12H4 M11 5l-7 7 7 7"),
    Arrow("M4 12h16 M13 5l7 7 -7 7"),
    Medal("M5 3h14l-4 8 M9 11L5 3 M9 3l3 6 3 -6 M12 10a6 6 0 1 1 0 12a6 6 0 1 1 0 -12 M10 16l1.5 1.5 3 -3"),
    Task("M3 6l2 2 4 -5 M12 6h9 M3 14l2 2 4 -5 M12 14h9 M12 20h6"),
    Star("M12 2l3 6.5 7 .9 -5.2 5 .9 7 -5.7 -3.3 -5.7 3.3 .9 -7 -5.2 -5 7 -.9z"),
    Pin("M12 22Q4 14 4 10a8 8 0 1 1 16 0q0 4 -8 12z M12 7a3 3 0 1 1 0 6a3 3 0 1 1 0 -6"),
    Trail("M5 20h11a4 4 0 1 0 0 -8H8a4 4 0 1 1 0 -8h9 M15 1l3 3 -3 3"),
    Settings("M3 7h4m5 0h9M3 17h9m5 0h4 M9.5 4.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0 -5 M14.5 14.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0 -5"),
    Shield("M12 2l8 3v6q0 7 -8 11 -8 -4 -8 -11V5z M8 12l3 3 5 -6"),
    Check("M4 12l5 5L20 6"),
    Close("M5 5l14 14 M5 19L19 5"),
    Info("M12 2a10 10 0 1 1 0 20a10 10 0 1 1 0 -20 M12 11v5 M12 7v.5"),
    Layers("M2 8l10 -5 10 5 -10 5z M2 12l10 5 10 -5 M2 16l10 5 10 -5"),
    Focus("M9 3H3v6 M15 3h6v6 M3 15v6h6 M21 15v6h-6 M12 8a4 4 0 1 1 0 8a4 4 0 1 1 0 -8"),
    Share("M12 15V2M7 7l5 -5 5 5M5 10H3v11h18V10h-2"),
    Play("M6 3l14 9 -14 9z"),
    Pause("M8 4v16M16 4v16"),
    Compare("M12 2v20M8 5H3v14h5M16 5h5v14h-5"),
    Trash("M3 6h18 M9 6V3h6v3 M6 6l1 15h10l1 -15 M10 10v7 M14 10v7"),
}

@Composable
fun Glyph(mark: Mark, size: Dp = 24.dp, tint: Color = LocalContentColor.current, filled: Boolean = false) {
    val path = remember(mark) {
        PathParser().parsePathString(mark.path).toPath().apply {
            if (mark == Mark.Explore) fillType = PathFillType.EvenOdd
        }
    }
    Canvas(Modifier.size(size)) {
        scale(this.size.minDimension / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            if (filled) drawPath(path, tint)
            if (!filled || mark != Mark.Explore) drawPath(path, tint, style = Stroke(1.55f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
