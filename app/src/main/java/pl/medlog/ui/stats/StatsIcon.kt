package pl.medlog.ui.stats

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Three bars. Drawn here because `material-icons-core` has no chart icon and `-extended` costs ~22 MB. */
val StatsIcon: ImageVector by lazy {
    ImageVector.Builder("Stats", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            bar(left = 4f, top = 10f)
            bar(left = 10f, top = 4f)
            bar(left = 16f, top = 13f)
        }
    }.build()
}

private fun androidx.compose.ui.graphics.vector.PathBuilder.bar(left: Float, top: Float) {
    moveTo(left, top)
    horizontalLineToRelative(4f)
    verticalLineTo(20f)
    horizontalLineToRelative(-4f)
    close()
}
