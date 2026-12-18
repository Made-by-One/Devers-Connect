package studio.madebyone.devers.connect

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeversThemeTest {
    @Test fun neutralAccentsFollowTheme() {
        for (value in listOf("default", "#000000", "#FFFFFF", "invalid")) {
            assertEquals(Color.White, accentColor(value, true))
            assertEquals(Color(0xFF202024), accentColor(value, false))
        }
    }

    @Test fun accentTextHasContrastAgainstRaisedSurfaces() {
        for (dark in listOf(true, false)) {
            val surface = if (dark) Color(0xFF242429) else Color(0xFFE9E9ED)
            for (hex in listOf("#000001", "#FEFFFF", "#777777", "#8B5CF6", "#2563EB", "#008577", "#D97706", "#E34F73", "#64748B")) {
                val fg = accentColor(hex, dark).luminance()
                val bg = surface.luminance()
                val ratio = (maxOf(fg, bg) + 0.05f) / (minOf(fg, bg) + 0.05f)
                assertTrue("$hex dark=$dark contrast=$ratio", ratio >= 4.5f)
            }
        }
    }
}
