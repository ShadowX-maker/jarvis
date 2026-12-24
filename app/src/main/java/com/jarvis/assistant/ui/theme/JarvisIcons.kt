package com.jarvis.assistant.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.unit.dp

/**
 * Lightweight 24dp rounded-stroke vector icons for Jarvis v2.1 (zero extra Gradle dependencies).
 */
object JarvisIcons {

    private fun strokeIcon(name: String, block: PathBuilder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).addPath(
            pathData = PathBuilder().apply(block).nodes,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ).build()
    }

    private fun fillIcon(name: String, block: PathBuilder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).addPath(
            pathData = PathBuilder().apply(block).nodes,
            fill = SolidColor(Color.Black)
        ).build()
    }

    val Back: ImageVector by lazy {
        strokeIcon("Back") {
            moveTo(15f, 18f); lineTo(9f, 12f); lineTo(15f, 6f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            moveTo(9f, 18f); lineTo(15f, 12f); lineTo(9f, 6f)
        }
    }

    val Home: ImageVector by lazy {
        strokeIcon("Home") {
            moveTo(3f, 10.5f); lineTo(12f, 3f); lineTo(21f, 10.5f)
            moveTo(5.5f, 9.5f); lineTo(5.5f, 20f); lineTo(18.5f, 20f); lineTo(18.5f, 9.5f)
            moveTo(9.5f, 20f); lineTo(9.5f, 14f); lineTo(14.5f, 14f); lineTo(14.5f, 20f)
        }
    }

    val Skills: ImageVector by lazy {
        strokeIcon("Skills") {
            moveTo(13f, 2f); lineTo(4f, 14f); lineTo(11f, 14f); lineTo(10f, 22f); lineTo(20f, 10f); lineTo(13f, 10f); close()
        }
    }

    val Memory: ImageVector by lazy {
        strokeIcon("Memory") {
            moveTo(6f, 4f); lineTo(18f, 4f); lineTo(18f, 20f); lineTo(6f, 20f); close()
            moveTo(9.5f, 9f); lineTo(14.5f, 9f)
            moveTo(9.5f, 13f); lineTo(14.5f, 13f)
            moveTo(9.5f, 16.5f); lineTo(12.5f, 16.5f)
        }
    }

    val Proactive: ImageVector by lazy {
        strokeIcon("Proactive") {
            moveTo(12f, 3f); lineTo(14.2f, 8.8f); lineTo(20f, 11f); lineTo(14.2f, 13.2f); lineTo(12f, 19f)
            lineTo(9.8f, 13.2f); lineTo(4f, 11f); lineTo(9.8f, 8.8f); close()
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            moveTo(12f, 15.2f)
            arcToRelative(3.2f, 3.2f, 0f, true, false, 0f, -6.4f)
            arcToRelative(3.2f, 3.2f, 0f, true, false, 0f, 6.4f)
            moveTo(12f, 3f); lineTo(12f, 5.2f)
            moveTo(12f, 18.8f); lineTo(12f, 21f)
            moveTo(3f, 12f); lineTo(5.2f, 12f)
            moveTo(18.8f, 12f); lineTo(21f, 12f)
            moveTo(5.6f, 5.6f); lineTo(7.2f, 7.2f)
            moveTo(16.8f, 16.8f); lineTo(18.4f, 18.4f)
            moveTo(18.4f, 5.6f); lineTo(16.8f, 7.2f)
            moveTo(7.2f, 16.8f); lineTo(5.6f, 18.4f)
        }
    }

    val History: ImageVector by lazy {
        strokeIcon("History") {
            moveTo(4f, 12f)
            arcToRelative(8f, 8f, 0f, true, true, 2.3f, 5.6f)
            moveTo(4f, 12f); lineTo(4f, 7f)
            moveTo(4f, 12f); lineTo(9f, 12f)
            moveTo(12f, 7.8f); lineTo(12f, 12.2f); lineTo(15f, 14f)
        }
    }

    val Mic: ImageVector by lazy {
        strokeIcon("Mic") {
            moveTo(9f, 6f)
            arcToRelative(3f, 3f, 0f, true, true, 6f, 0f)
            lineTo(15f, 11f)
            arcToRelative(3f, 3f, 0f, true, true, -6f, 0f)
            close()
            moveTo(5.5f, 11f)
            arcToRelative(6.5f, 6.5f, 0f, false, false, 13f, 0f)
            moveTo(12f, 17.5f); lineTo(12f, 21f)
            moveTo(8.5f, 21f); lineTo(15.5f, 21f)
        }
    }

    val MicOff: ImageVector by lazy {
        strokeIcon("MicOff") {
            moveTo(9f, 6f)
            arcToRelative(3f, 3f, 0f, true, true, 6f, 0f)
            lineTo(15f, 10.5f)
            moveTo(9f, 9f); lineTo(9f, 11f)
            arcToRelative(3f, 3f, 0f, false, false, 4.7f, 2.5f)
            moveTo(5.5f, 11f)
            arcToRelative(6.5f, 6.5f, 0f, false, false, 10.3f, 5.3f)
            moveTo(12f, 17.5f); lineTo(12f, 21f)
            moveTo(3.5f, 3.5f); lineTo(20.5f, 20.5f)
        }
    }

    val StopSquare: ImageVector by lazy {
        fillIcon("StopSquare") {
            moveTo(6f, 6f); lineTo(18f, 6f); lineTo(18f, 18f); lineTo(6f, 18f); close()
        }
    }

    val Speaker: ImageVector by lazy {
        strokeIcon("Speaker") {
            moveTo(4f, 9.5f); lineTo(8.2f, 9.5f); lineTo(13f, 5.5f); lineTo(13f, 18.5f); lineTo(8.2f, 14.5f); lineTo(4f, 14.5f); close()
            moveTo(16.2f, 9f); arcToRelative(4.2f, 4.2f, 0f, false, true, 0f, 6f)
            moveTo(18.6f, 6.5f); arcToRelative(7.6f, 7.6f, 0f, false, true, 0f, 11f)
        }
    }

    val SpeakerOff: ImageVector by lazy {
        strokeIcon("SpeakerOff") {
            moveTo(4f, 9.5f); lineTo(8.2f, 9.5f); lineTo(13f, 5.5f); lineTo(13f, 18.5f); lineTo(8.2f, 14.5f); lineTo(4f, 14.5f); close()
            moveTo(16.5f, 9.5f); lineTo(21f, 14.5f)
            moveTo(21f, 9.5f); lineTo(16.5f, 14.5f)
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("Lock") {
            moveTo(6.5f, 11f); lineTo(17.5f, 11f); lineTo(17.5f, 20f); lineTo(6.5f, 20f); close()
            moveTo(8.5f, 11f); lineTo(8.5f, 8f)
            arcToRelative(3.5f, 3.5f, 0f, false, true, 7f, 0f); lineTo(15.5f, 11f)
        }
    }

    val Key: ImageVector by lazy {
        strokeIcon("Key") {
            moveTo(8.5f, 15.5f)
            arcToRelative(4f, 4f, 0f, true, false, 0f, -8f)
            arcToRelative(4f, 4f, 0f, true, false, 0f, 8f)
            moveTo(12.2f, 11.5f); lineTo(20.5f, 11.5f)
            moveTo(17.5f, 11.5f); lineTo(17.5f, 14.5f)
            moveTo(20f, 11.5f); lineTo(20f, 13.8f)
        }
    }

    val Person: ImageVector by lazy {
        strokeIcon("Person") {
            moveTo(12f, 11.5f)
            arcToRelative(3.6f, 3.6f, 0f, true, false, 0f, -7.2f)
            arcToRelative(3.6f, 3.6f, 0f, true, false, 0f, 7.2f)
            moveTo(5f, 19.5f)
            arcToRelative(7f, 5.5f, 0f, false, true, 14f, 0f)
        }
    }

    val Globe: ImageVector by lazy {
        strokeIcon("Globe") {
            moveTo(12f, 20.5f)
            arcToRelative(8.5f, 8.5f, 0f, true, false, 0f, -17f)
            arcToRelative(8.5f, 8.5f, 0f, true, false, 0f, 17f)
            moveTo(3.8f, 12f); lineTo(20.2f, 12f)
            moveTo(12f, 3.5f)
            arcToRelative(4f, 8.5f, 0f, false, true, 0f, 17f)
            arcToRelative(4f, 8.5f, 0f, false, true, 0f, -17f)
        }
    }

    val Bell: ImageVector by lazy {
        strokeIcon("Bell") {
            moveTo(6.5f, 16f); lineTo(6.5f, 10.5f)
            arcToRelative(5.5f, 5.5f, 0f, false, true, 11f, 0f); lineTo(17.5f, 16f)
            lineTo(19.5f, 18f); lineTo(4.5f, 18f); close()
            moveTo(10f, 19.5f); arcToRelative(2.2f, 2.2f, 0f, false, false, 4f, 0f)
        }
    }

    val Shield: ImageVector by lazy {
        strokeIcon("Shield") {
            moveTo(12f, 3f); lineTo(19f, 6f); lineTo(19f, 11.5f)
            arcToRelative(8.5f, 8.5f, 0f, false, true, -7f, 9.2f)
            arcToRelative(8.5f, 8.5f, 0f, false, true, -7f, -9.2f)
            lineTo(5f, 6f); close()
        }
    }

    val Sun: ImageVector by lazy {
        strokeIcon("Sun") {
            moveTo(12f, 15.5f)
            arcToRelative(3.5f, 3.5f, 0f, true, false, 0f, -7f)
            arcToRelative(3.5f, 3.5f, 0f, true, false, 0f, 7f)
            moveTo(12f, 3f); lineTo(12f, 5.2f)
            moveTo(12f, 18.8f); lineTo(12f, 21f)
            moveTo(3f, 12f); lineTo(5.2f, 12f)
            moveTo(18.8f, 12f); lineTo(21f, 12f)
            moveTo(5.8f, 5.8f); lineTo(7.4f, 7.4f)
            moveTo(16.6f, 16.6f); lineTo(18.2f, 18.2f)
            moveTo(18.2f, 5.8f); lineTo(16.6f, 7.4f)
            moveTo(7.4f, 16.6f); lineTo(5.8f, 18.2f)
        }
    }

    val Moon: ImageVector by lazy {
        strokeIcon("Moon") {
            moveTo(19.5f, 14.5f)
            arcToRelative(7.8f, 7.8f, 0f, true, true, -10f, -10f)
            arcToRelative(6.2f, 6.2f, 0f, false, false, 10f, 10f)
            close()
        }
    }

    val Book: ImageVector by lazy {
        strokeIcon("Book") {
            moveTo(4f, 5.5f); lineTo(12f, 7f); lineTo(20f, 5.5f); lineTo(20f, 18.5f); lineTo(12f, 20f); lineTo(4f, 18.5f); close()
            moveTo(12f, 7f); lineTo(12f, 20f)
        }
    }

    val PhoneControl: ImageVector by lazy {
        strokeIcon("PhoneControl") {
            moveTo(7f, 3f); lineTo(17f, 3f); lineTo(17f, 21f); lineTo(7f, 21f); close()
            moveTo(10.5f, 18f); lineTo(13.5f, 18f)
            moveTo(10f, 7f); lineTo(14f, 7f)
        }
    }

    val Tool: ImageVector by lazy {
        strokeIcon("Tool") {
            moveTo(14.7f, 6.3f)
            arcToRelative(4f, 4f, 0f, false, false, -5.2f, 5.2f)
            lineTo(4f, 17f); lineTo(7f, 20f); lineTo(12.5f, 14.5f)
            arcToRelative(4f, 4f, 0f, false, false, 5.2f, -5.2f)
            lineTo(15.2f, 11.8f); lineTo(12.2f, 8.8f); close()
        }
    }

    val SoundWave: ImageVector by lazy {
        strokeIcon("SoundWave") {
            moveTo(4f, 10f); lineTo(4f, 14f)
            moveTo(8f, 6.5f); lineTo(8f, 17.5f)
            moveTo(12f, 4f); lineTo(12f, 20f)
            moveTo(16f, 7.5f); lineTo(16f, 16.5f)
            moveTo(20f, 10.5f); lineTo(20f, 13.5f)
        }
    }
}
