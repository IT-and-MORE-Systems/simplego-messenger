package chat.simplex.common.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp

/**
 * SimpleGo: the line icons of the approved messenger designs, with the SVG path data of the
 * design files (rect and circle elements written as paths), drawn with round caps and joins in
 * one colour. The setup assistant has its own copy in the Android module.
 */
class SimpleGoIcon(val strokeWidth: Float, val paths: List<String>, val viewport: Float = 24f, val filled: Set<Int> = emptySet())

object SimpleGoDesignIcons {
  val Menu = SimpleGoIcon(2.2f, listOf("M4 7h16M4 12h16M4 17h16"))
  // The arc flags are written apart ("0 0 1" instead of "011"): the path parser misreads the compact form
  val Scan = SimpleGoIcon(1.8f, listOf("M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3", "M8 12h8"))
  val Shield = SimpleGoIcon(1.8f, listOf("M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6l7-3z"))
  val ShieldCheck = SimpleGoIcon(1.8f, listOf("M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6l7-3z", "M9 12l2 2 4-4"))
  // The shield of the warning state: the outline of the design with the exclamation mark of the setup's shield
  val ShieldAlert = SimpleGoIcon(1.8f, listOf("M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6l7-3z", "M12 8.5v4M12 15.5h0"))
  val Note = SimpleGoIcon(1.8f, listOf("M6 3h9l3 3v15H6z", "M9 11h6M9 15h6"))
  val Link = SimpleGoIcon(1.8f, listOf("M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1", "M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"))
  val Person = SimpleGoIcon(1.8f, listOf(circle(12f, 9f, 3.5f), "M5 20c1.2-3.5 4-5 7-5s5.8 1.5 7 5"))
  val Archive = SimpleGoIcon(1.8f, listOf("M4 7h16v12a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1z", "M3 4h18v3H3zM10 11h4"))
  val Lists = SimpleGoIcon(1.8f, listOf("M5 6h14M5 12h14M5 18h9", "M18 16v4M16 18h4"))
  val Settings = SimpleGoIcon(
    1.8f,
    listOf(circle(12f, 12f, 3f), "M12 3v2.5M12 18.5V21M3 12h2.5M18.5 12H21M5.6 5.6l1.8 1.8M16.6 16.6l1.8 1.8M5.6 18.4l1.8-1.8M16.6 7.4l1.8-1.8")
  )
  val Close = SimpleGoIcon(2.4f, listOf("M6 6l12 12M18 6L6 18"))
  val Back = SimpleGoIcon(2.2f, listOf("M15 5l-7 7 7 7"))
  val Tor = SimpleGoIcon(1.8f, listOf(circle(12f, 12f, 8f), circle(12f, 12f, 4f), circle(12f, 12f, 1f)))
  val Servers = SimpleGoIcon(1.8f, listOf(rect(4f, 4f, 16f, 7f, 2f), rect(4f, 13f, 16f, 7f, 2f), "M8 7.5h.01M8 16.5h.01"))
  val Lock = SimpleGoIcon(1.8f, listOf(rect(5f, 10.5f, 14f, 10f, 2.5f), "M8.5 10.5V7.5a3.5 3.5 0 0 1 7 0v3"))
  val Bell = SimpleGoIcon(1.8f, listOf("M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15L6 16z"))

  // SimpleGo main screen (Main.dc.html)
  val Search = SimpleGoIcon(2f, listOf(circle(11f, 11f, 6.5f), "M16 16l4.5 4.5"))
  val Vault = SimpleGoIcon(1.75f, listOf(rect(3.5f, 5f, 17f, 14f, 2.5f), circle(12f, 12f, 3f), "M12 9v1M12 14v1M9 12h1M14 12h1M17 9.5v5"))
  // The sections (template release 1)
  val Messages = SimpleGoIcon(1.75f, listOf("M4 4.5h16v11.5H9.5L4 20.5z"))
  val Channels = SimpleGoIcon(1.75f, listOf("M4 10v4h3l7 4.5V5.5L7 10z", "M17.5 9.5a3.5 3.5 0 0 1 0 5"))
  val Groups = SimpleGoIcon(1.75f, listOf(circle(9f, 8.5f, 3f), "M3.5 19a5.5 5.5 0 0 1 11 0", circle(16.5f, 9.5f, 2.5f), "M15.5 14.2a4.6 4.6 0 0 1 5 4.8"))
  /** Nine filled squares; the stroke is only as wide as the drawing needs one. */
  val Apps = SimpleGoIcon(0.01f, listOf(4f, 10f, 16f).flatMap { y -> listOf(4f, 10f, 16f).map { x -> rect(x, y, 4f, 4f, 0.6f) } }, filled = (0..8).toSet())
  val Spaces = SimpleGoIcon(1.75f, listOf(rect(3.5f, 5f, 17f, 14f, 2f), "M12 5v14"))
  val Incognito = SimpleGoIcon(1.75f, listOf("M3 11h18", "M6 11l1.5-5.5h9L18 11", circle(7.5f, 15.5f, 2.5f), circle(16.5f, 15.5f, 2.5f), "M10 15.5h4"))
  val Globe = SimpleGoIcon(1.75f, listOf(circle(12f, 12f, 9f), "M3 12h18", "M12 3a14 14 0 0 1 0 18a14 14 0 0 1 0-18z"))
  val Layers = SimpleGoIcon(1.75f, listOf("M12 3l9 5-9 5-9-5z", "M3 13l9 5 9-5"))
  val AppLock = SimpleGoIcon(1.75f, listOf(rect(5.5f, 11f, 13f, 9f, 2f), "M8.5 11V8a3.5 3.5 0 0 1 7 0v3"))
  val FoldDown = SimpleGoIcon(2.2f, listOf("M5 9l7 7 7-7"))
  val Check = SimpleGoIcon(2f, listOf("M5 12.5l4.5 4.5L19 7.5"))
  // The Apps page and its menus (template release 2)
  val Store = SimpleGoIcon(1.75f, listOf("M5.5 4.5h13l1.5 4.5H4z", "M4 9v1.5a2.7 2.7 0 0 0 5.3 0 2.7 2.7 0 0 0 5.4 0 2.7 2.7 0 0 0 5.3 0V9", "M5.5 13.5v6h13v-6"))
  val Power = SimpleGoIcon(1.8f, listOf("M12 3.5v8", "M7 6.5a7.5 7.5 0 1 0 10 0"))
  val Trash = SimpleGoIcon(1.8f, listOf("M4.5 7h15", "M9.5 7V4.5h5V7", "M6.5 7l1 13h9l1-13", "M10.5 11v5.5M13.5 11v5.5"))
  val WarningSign = SimpleGoIcon(1.8f, listOf("M12 4.2L21 19.5H3z", "M12 10v4.6M12 17h.01"))
  // The arrow of a row and the lines below an open contact (release 3, B35e), from the preview
  val FoldArrow = SimpleGoIcon(2.3f, listOf("M5 9l7 7 7-7"))
  val FoldStar = SimpleGoIcon(1.75f, listOf("M12 4.2l2.4 5 5.4.7-4 3.8 1 5.4L12 16.4l-4.8 2.7 1-5.4-4-3.8 5.4-.7z"))
  val FoldStarOn = SimpleGoIcon(1.75f, FoldStar.paths, filled = setOf(0))
  val FoldRead = SimpleGoIcon(1.75f, listOf("M4 6h16v10.5H10L6 20v-3.5H4z"))
  val FoldMute = SimpleGoIcon(1.75f, listOf("M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15z", "M10 20.5a2 2 0 0 0 4 0M3.5 3.5l17 17"))
  val FoldInfo = SimpleGoIcon(1.75f, listOf(circle(12f, 12f, 9f), "M12 11v5.5M12 7.8h.01"))
  val FoldShield = SimpleGoIcon(1.75f, listOf("M12 3.5l7 2.8v5.2c0 4.3-3 7.7-7 9.3-4-1.6-7-5-7-9.3V6.3z", "M9 12l2.2 2.2L15.2 10"))
  val FoldClear = SimpleGoIcon(1.75f, listOf("M4 12a8 8 0 1 0 2.5-5.8", "M4 4.5v4h4M12 8v4.5l3 1.8"))
  val FoldTrash = SimpleGoIcon(1.75f, listOf("M4.5 7h15", "M9.5 7V4.5h5V7", "M6.5 7l1 13h9l1-13", "M10.5 11v5.5M13.5 11v5.5"))
  /** The pen of "Set contact name", a line of another kind than a contact. */
  val FoldName = SimpleGoIcon(1.75f, listOf("M4 20h4L19 9l-4-4L4 16z", "M13.5 6.5l4 4"))

  // The favourites bar and its menus (B35c)
  val Star = SimpleGoIcon(1.8f, listOf("M12 3.8l2.5 5.2 5.7.8-4.1 4 1 5.7-5.1-2.7-5.1 2.7 1-5.7-4.1-4 5.7-.8z"))
  val StarOff = SimpleGoIcon(1.8f, listOf(Star.paths[0], "M4 4l16 16"))
  val ArrowUp = SimpleGoIcon(1.8f, listOf("M12 19V5", "M6 11l6-6 6 6"))
  val ArrowDown = SimpleGoIcon(1.8f, listOf("M12 5v14", "M6 13l6 6 6-6"))
  val ChevronRight = SimpleGoIcon(2.4f, listOf("M9 6l6 6-6 6"))
  // The clipboard of "Link aus der Zwischenablage" (Sascha, 2026-11-22: a gold paste symbol without a ring)
  val Paste = SimpleGoIcon(1.8f, listOf(rect(8.5f, 3f, 7f, 4f, 1.2f), "M8.5 5H7a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-1.5", "M9 13h6M9 16.5h4"))
  val ScanBold = SimpleGoIcon(2f, Scan.paths)
  val LinkBold = SimpleGoIcon(2f, Link.paths)

  internal fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String =
    "M${x + r} ${y}H${x + w - r}A$r $r 0 0 1 ${x + w} ${y + r}V${y + h - r}" +
        "A$r $r 0 0 1 ${x + w - r} ${y + h}H${x + r}A$r $r 0 0 1 $x ${y + h - r}V${y + r}A$r $r 0 0 1 ${x + r} ${y}Z"

  internal fun circle(cx: Float, cy: Float, r: Float): String =
    "M${cx - r} ${cy}A$r $r 0 1 0 ${cx + r} ${cy}A$r $r 0 1 0 ${cx - r} ${cy}Z"
}

@Composable
fun SimpleGoIconView(icon: SimpleGoIcon, size: Dp, color: Color, modifier: Modifier = Modifier) {
  val vector = remember(icon, size) {
    val builder = ImageVector.Builder(defaultWidth = size, defaultHeight = size, viewportWidth = icon.viewport, viewportHeight = icon.viewport)
    for ((index, data) in icon.paths.withIndex()) {
      builder.addPath(
        pathData = addPathNodes(data),
        fill = if (icon.filled.contains(index)) SolidColor(Color.White) else null,
        stroke = SolidColor(Color.White),
        strokeLineWidth = icon.strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
      )
    }
    builder.build()
  }
  Image(rememberVectorPainter(vector), contentDescription = null, modifier = modifier.size(size), colorFilter = ColorFilter.tint(color))
}
