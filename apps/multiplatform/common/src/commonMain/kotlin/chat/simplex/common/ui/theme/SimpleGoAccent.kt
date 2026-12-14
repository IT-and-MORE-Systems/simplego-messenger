package chat.simplex.common.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

/**
 * An accent colour of the profile (Phone handover 16.1): [main] (rings, borders, glows), [top] and [low]
 * (the gradient of a filled ring: top, main at 55 %, low), [surface] (its dark surface: the handle's
 * fill, the globe's ground) and [glyph] (the light line of an icon).
 */
@Immutable
data class SimpleGoAccentColors(val main: Color, val top: Color, val low: Color, val surface: Color, val glyph: Color)

/**
 * B34: every value written "accent" in section 16 comes from here. Android has no choice of accent yet:
 * gold. When the nine colours of the Phone come to Android, they are set here and the Dock follows.
 */
object SimpleGoAccent {
  val Gold = SimpleGoAccentColors(
    main = Color(0xFFD4AF37),
    top = Color(0xFFEACB6B),
    low = Color(0xFFB8952A),
    surface = Color(0xFF2A2416),
    glyph = Color(0xFFFFF3C4),
  )

  /** The accent of the open profile. */
  val current = mutableStateOf(Gold)
}
