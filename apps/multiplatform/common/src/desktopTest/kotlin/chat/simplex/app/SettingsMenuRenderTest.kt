package chat.simplex.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import chat.simplex.common.model.*
import chat.simplex.common.simplego.SimpleGoRootSwitches
import chat.simplex.common.simplego.SimpleGoVaultSetting
import chat.simplex.common.simplego.apps.SgAppState
import chat.simplex.common.simplego.apps.SgApps
import chat.simplex.common.simplego.apps.SgAppsRecord
import chat.simplex.common.simplego.dock.DockPackages
import chat.simplex.common.simplego.dock.SgDock
import chat.simplex.common.simplego.favourites.FavTarget
import chat.simplex.common.simplego.favourites.Favourites
import chat.simplex.common.simplego.favourites.FavouritesOfRoot
import chat.simplex.common.simplego.favourites.SgFavourites
import chat.simplex.common.simplego.keyboard.SgTyping
import chat.simplex.common.simplego.settings.SgAutoLock
import chat.simplex.common.simplego.settings.SgStorage
import chat.simplex.common.simplego.settings.SgTextSizeSetting
import chat.simplex.common.simplego.text.SgText
import chat.simplex.common.simplego.text.SgTextStep
import chat.simplex.common.ui.theme.SimpleGo
import chat.simplex.common.ui.theme.SpaceGrotesk
import chat.simplex.common.ui.theme.simpleGoTextStyle
import chat.simplex.common.views.helpers.formatBytes
import chat.simplex.common.views.usersettings.*
import chat.simplex.res.*
import dev.icerock.moko.resources.StringResource
import kotlinx.coroutines.CoroutineDispatcher
import org.jetbrains.skia.Image
import org.junit.Rule
import org.junit.rules.Timeout
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Settings (B36) as they are drawn, at the width of a phone: the rows of the first page with everything on, with
 * the Apps off and without the Dock, their second lines in both languages, and every page in all four text sizes.
 * With SIMPLEGO_RENDER_DIR the pictures are written there.
 */
@OptIn(InternalComposeUiApi::class)
class SettingsMenuRenderTest {
  @get:Rule
  val limit: Timeout = Timeout.seconds(180)

  private val out = System.getenv("SIMPLEGO_RENDER_DIR")
  private val px = 2.25f
  private val userBefore = SgFavourites.user

  /** 360 dp wide, the narrowest phone, and the two phones of the lab, 411 dp. */
  private val narrow = 360

  @BeforeTest
  fun setUp() {
    SgDock.enabled = true
    SgDock.appEnabled = { true }
    SgDock.assignment.value = DockPackages.default
    SgDock.registerHints()
    SgDock.registerMute()
    SgDock.registerLocks({ true }, {}, {}, {})
    SgApps.enabled = true
    SgApps.load(SgAppsRecord())
    SgAutoLock.enabled = true
    SimpleGoRootSwitches.enabled = true
    SimpleGoRootSwitches.metaClean.value = false
    SimpleGoVaultSetting.enabled = true
    SimpleGoConnectionStatus.enabled = true
    SgStorage.enabled = true
    SgStorage.history.value = 12_582_912
    SgTyping.enabled = true
    SgTextSizeSetting.enabled = true
    SgFavourites.enabled = true
    SgFavourites.user = { 1L }
    SgFavourites.open(FavouritesOfRoot(mapOf(1L to Favourites(entries = listOf(FavTarget.Chats)))))
    SgFavourites.write = { true }
    SimpleGoSecurityCentre.results.value = mapOf(SecurityCheck.TOR to SecurityResult.TorConnected, SecurityCheck.SERVERS to SecurityResult.Servers(3, 4))
    SimpleGoSecurityCentre.torReady.value = true
    SimpleGoSecurityCentre.runningTor.value = false
    SimpleGoSecurityCentre.relays.value = listOf(
      SimpleGoRelay(false, "abcd…wxyz.onion", SimpleGoRelayState.REACHABLE),
      SimpleGoRelay(false, "relay.example.org", SimpleGoRelayState.NOT_REACHABLE),
      SimpleGoRelay(true, "abcd…wxyz.onion", SimpleGoRelayState.CHECKING),
      SimpleGoRelay(true, "relay.example.org", SimpleGoRelayState.CANT_CHECK),
    )
  }

  @AfterTest
  fun tearDown() {
    SgText.step.value = SgTextStep.NORMAL
    SgDock.enabled = false
    SgDock.handlers.clear()
    SgDock.appEnabled = { false }
    SgApps.enabled = false
    SgApps.reset()
    SgAutoLock.enabled = false
    SimpleGoRootSwitches.enabled = false
    SimpleGoVaultSetting.enabled = false
    SimpleGoConnectionStatus.enabled = false
    SgStorage.enabled = false
    SgStorage.forget()
    SgTyping.enabled = false
    SgTextSizeSetting.enabled = false
    SgFavourites.enabled = false
    SgFavourites.write = { false }
    SgFavourites.forget()
    SgFavourites.user = userBefore
    SimpleGoSecurityCentre.clear()
    SimpleGoSettingsNav.reset()
  }

  private class BetweenFrames : CoroutineDispatcher() {
    private val queue = ConcurrentLinkedQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
      queue.add(block)
    }

    fun run() {
      while (true) (queue.poll() ?: return).run()
    }
  }

  private fun scene(dp: Int, height: Int, content: @Composable BoxScope.() -> Unit, act: (ImageComposeScene, (Int) -> Image) -> Unit) {
    val between = BetweenFrames()
    ImageComposeScene(width = (dp * px).toInt(), height = height, density = Density(px), coroutineContext = between) {
      Box(Modifier.fillMaxSize().background(SimpleGo.Background), content = content)
    }.use { scene ->
      var t = 0L
      act(scene) { n -> (0 until n).map { between.run(); t += 16_666_667L; scene.render(t).also { between.run() } }.last() }
    }
  }

  private fun save(name: String, image: Image) {
    if (out != null) File(out, "$name.png").writeBytes(image.encodeToData()!!.bytes)
  }

  private fun inLocale(locale: Locale, run: () -> Unit) {
    val before = Locale.getDefault()
    Locale.setDefault(locale)
    try { run() } finally { Locale.setDefault(before) }
  }

  private fun s(res: StringResource, locale: Locale) = res.localized(locale)

  /** The rows of the first page as they stand, group by group. */
  private fun menu(): List<Pair<String?, List<Pair<String, String>>>> {
    var found = emptyList<Pair<String?, List<Pair<String, String>>>>()
    scene(narrow, 100, {
      found = settingsMenu(notifications = true).map { g -> g.title to g.rows.map { it.title to it.line } }
    }) { _, frames -> frames(2) }
    return found
  }

  private val languages: (Locale) -> List<String> = { l -> listOf("English", "Deutsch", s(MR.strings.sx_settings_language_system, l)) }

  @Test
  fun theFirstPageHasEveryRowWithItsStateInBothLanguages() {
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      val german = locale == Locale.GERMAN
      val menu = menu()
      assertEquals(
        listOf(null, s(MR.strings.sx_settings_section_connection, locale), s(MR.strings.sx_settings_section_privacy, locale), s(MR.strings.sx_settings_section_device, locale)),
        menu.map { it.first },
      )
      val rows = menu.flatMap { it.second }
      assertEquals(
        if (german) listOf("Apps", "Tor", "Relays", "Sperre", "Dateien", "GO", "Mitteilungen", "Darstellung", "Tippen", "Anzeige und Sprache", "Speicher", "Über")
        else listOf("Apps", "Tor", "Relays", "Lock", "Files", "GO", "Notifications", "Appearance", "Typing", "Display and language", "Storage", "About"),
        rows.map { it.first },
      )
      val lines = rows.associate { it.first to it.second }
      val expected = if (german) mapOf(
        "Apps" to "2 aktiv", "Tor" to "Verbunden", "Relays" to "3 von 4 erreichbar", "Sperre" to "Standby",
        "Dateien" to "Kopien im Tresor behalten Metadaten", "GO" to "Doppeltipp: Standby", "Mitteilungen" to "An",
        "Darstellung" to "Textgröße: Normal", "Tippen" to "Gesten und Abkürzungen",
        "Speicher" to "Chatverlauf, ${formatBytes(12_582_912)}", "Über" to "Version und Lizenzen",
      ) else mapOf(
        "Apps" to "2 active", "Tor" to "Connected", "Relays" to "3 of 4 reachable", "Lock" to "Standby",
        "Files" to "Vault copies keep their metadata", "GO" to "Double tap: Standby", "Notifications" to "On",
        "Appearance" to "Text size: Normal", "Typing" to "Gestures and shortcuts",
        "Storage" to "Chat history, ${formatBytes(12_582_912)}", "About" to "Version and licences",
      )
      for ((title, line) in expected) assertEquals(line, lines[title], "$locale: $title")
      assertTrue(lines[if (german) "Anzeige und Sprache" else "Display and language"] in languages(locale))
    }
  }

  @Test
  fun theSecondLinesFollowTheState() = inLocale(Locale.ENGLISH) {
    SimpleGoRootSwitches.metaClean.value = true
    SgAutoLock.deactivated.value = true
    SgDock.assignment.value = DockPackages.default.copy(doubleTap = null)
    SgText.step.value = SgTextStep.EXTRA_LARGE
    SimpleGoSecurityCentre.torReady.value = false
    var lines = menu().flatMap { it.second }.associate { it.first to it.second }
    assertEquals("Vault copies without metadata", lines["Files"])
    assertEquals("Deactivated", lines["Lock"])
    assertEquals("Double tap: Off", lines["GO"])
    assertEquals("Text size: Extra large", lines["Appearance"])
    assertEquals("Can't check: Tor not ready", lines["Relays"])
    SgAutoLock.deactivated.value = false
    SgAutoLock.hard.value = true
    SimpleGoSecurityCentre.runningTor.value = true
    lines = menu().flatMap { it.second }.associate { it.first to it.second }
    assertEquals("Deactivated", lines["Lock"], "hard mode")
    assertEquals("Checking reachability…", lines["Relays"])
    SgAutoLock.hard.value = false
  }

  @Test
  fun withGroupsAndTheVaultOffAndWithoutTheDock() = inLocale(Locale.ENGLISH) {
    SgApps.load(SgAppsRecord(mapOf(SgApps.GROUPS to SgAppState.INSTALLED, SgApps.VAULT to SgAppState.INSTALLED)))
    var rows = menu().flatMap { it.second }
    assertEquals("0 active", rows.first { it.first == "Apps" }.second, "Incognito and Tor are required, not counted")
    assertTrue(rows.any { it.first == "Files" }, "a Vault that is off still files what arrives")

    SgApps.load(SgAppsRecord(mapOf(SgApps.VAULT to SgAppState.ABSENT)))
    rows = menu().flatMap { it.second }
    assertTrue(rows.none { it.first == "Files" }, "a removed Vault files nothing")

    SgDock.enabled = false
    rows = menu().flatMap { it.second }
    assertEquals("Connection status", rows.first { it.first == "GO" }.second)

    SimpleGoConnectionStatus.enabled = false
    rows = menu().flatMap { it.second }
    assertTrue(rows.none { it.first == "GO" })
    assertTrue(rows.any { it.first == "Notifications" })
  }

  private val pages = SimpleGoSettingsPage.entries - setOf(
    SimpleGoSettingsPage.APP_INFO, SimpleGoSettingsPage.CODE_HINT, SimpleGoSettingsPage.CODE_DONE,
  )

  private fun fontScale(step: SgTextStep) = step.factor

  @Test
  fun everyPageAtEveryStepAndInBothLanguages() {
    // Nothing of a check of the relays runs here: the core is not there
    SimpleGoSecurityCentre.runningTor.value = true
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      for (step in SgTextStep.entries) {
        SgText.step.value = step
        for (page in pages) {
          SimpleGoSettingsNav.reset(page)
          scene(narrow, 2600, {
            CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) {
              SimpleGoSettingsBoard(shown = true, bottomInset = 0.dp) {}
            }
          }) { _, frames -> save("page-${page.name.lowercase()}-$step-${locale.language}", frames(40)) }
        }
      }
    }
  }

  /** The width in dp of a row's title and second line on the first page, at 360 dp: less the margins, icon and chevron. */
  private val rowWidth = 360 - 32 - 28 - 34 - 12 - 12 - 14

  @Test
  fun noWordOfTheMenuIsBrokenAtAnyStep() {
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      // With and without the cleaning of the copies: the Files row has a line of its own for each
      for (clean in listOf(false, true)) for (step in SgTextStep.entries) {
        SimpleGoRootSwitches.metaClean.value = clean
        val rows = menu().flatMap { it.second }
        val words = rows.flatMap { (title, line) -> title.split(' ').map { it to 16f } + line.split(' ').map { it to 14f } }
        val broken = mutableListOf<String>()
        scene(narrow, 100, {
          CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) {
            val measurer = rememberTextMeasurer()
            broken.clear()
            for ((word, size) in words) if (measurer.measure(word, simpleGoTextStyle(size, SimpleGo.Text), softWrap = false).size.width > rowWidth * px) broken += word
          }
        }) { _, frames -> frames(1) }
        assertEquals(emptyList(), broken, "$locale, $step, clean $clean")
      }
    }
  }

  @Test
  fun everyPageTitleStandsInItsLineWithoutBeingCut() {
    // The room between the chevron and the star, less the padding of the title
    val room = (360 - 120) * px
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      for (step in SgTextStep.entries) {
        val titles = SgSettingsPages.all.map { s(it.name, locale) } + s(MR.strings.sx_start_settings, locale) + s(MR.strings.sx_apps_info, locale)
        val cut = mutableListOf<String>()
        scene(narrow, 100, {
          CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) {
            val measurer = rememberTextMeasurer()
            cut.clear()
            // SgFitText steps down to three quarters of the size before it cuts
            for (title in titles) if (measurer.measure(title, simpleGoTextStyle(22f * 0.75f, SimpleGo.Text, FontWeight.SemiBold, SpaceGrotesk), softWrap = false).size.width > room) cut += title
          }
        }) { _, frames -> frames(1) }
        assertEquals(emptyList(), cut, "$locale, $step")
      }
    }
  }

  @Test
  fun theFourNamesOfTheTextSizesFitAndStepDownTogether() {
    for (dp in listOf(360, 411)) for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      var size = 0f
      var tooWide = emptyList<String>()
      val names = SgTextStep.entries.map { s(textStepKey(it), locale) }
      // As the card: the page's margins, the card's padding and gaps, the padding of a field
      val room = ((dp - 32) - 8 - 12) / 4 - 8
      scene(dp, 100, {
        size = textStepNameSize(names, room.dp)
        val measurer = rememberTextMeasurer()
        tooWide = names.filter { measurer.measure(it, simpleGoTextStyle(size, SimpleGo.Text, FontWeight.Medium), softWrap = false).size.width > room * px }
      }) { _, frames -> frames(1) }
      println("text size names: $dp dp, $locale: $size")
      assertEquals(emptyList(), tooWide, "$dp, $locale at $size")
      assertTrue(size >= 9f && size <= 14f)
    }
  }

  private fun find(image: Image, color: Color, left: Float, top: Float, right: Float, bottom: Float, tolerance: Float = 0.1f): FloatArray? {
    val map = image.toComposeImageBitmap().toPixelMap()
    var box: FloatArray? = null
    for (y in (top * px).toInt() until minOf(map.height, (bottom * px).toInt())) for (x in (left * px).toInt() until minOf(map.width, (right * px).toInt())) {
      val c = map[x, y]
      if (kotlin.math.abs(c.red - color.red) > tolerance || kotlin.math.abs(c.green - color.green) > tolerance || kotlin.math.abs(c.blue - color.blue) > tolerance) continue
      val b = box ?: floatArrayOf(x.toFloat(), y.toFloat(), x + 1f, y + 1f).also { box = it }
      b[0] = minOf(b[0], x.toFloat()); b[1] = minOf(b[1], y.toFloat()); b[2] = maxOf(b[2], x + 1f); b[3] = maxOf(b[3], y + 1f)
    }
    return box
  }

  @Test
  fun theSampleMessageGrowsWithTheStep() {
    var small = 0
    var large = 0
    for (step in listOf(SgTextStep.SMALL, SgTextStep.EXTRA_LARGE)) {
      scene(411, 700, {
        CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) { SgSampleMessage() }
      }) { _, frames ->
        val image = frames(30)
        save("sample-$step", image)
        val box = find(image, SimpleGo.Secondary, 0f, 0f, 411f, 300f, tolerance = 0.25f)!!
        val height = (box[3] - box[1]).toInt()
        if (step == SgTextStep.SMALL) small = height else large = height
      }
    }
    assertTrue(large > small, "small $small, extra large $large")
  }

  /** A sheet and the calculator's circle lie above the pages, also above a page that was pushed. */
  @Test
  fun theSheetOfAPushedPageLiesAboveIt() {
    SimpleGoSettingsNav.reset()
    SimpleGoSettingsNav.push(SimpleGoSettingsPage.APPEARANCE)
    scene(411, 1800, { SimpleGoSettingsBoard(shown = true, bottomInset = 0.dp) {} }) { _, frames ->
      val before = frames(60).toComposeImageBitmap().toPixelMap()
      SimpleGoSettingsNav.sheet.value = SimpleGoSettingsSheet.THEME
      val image = frames(60)
      save("sheet-above-page", image)
      // The sheet and the dimming under it change much of the screen; hidden behind the page, nothing would change
      val after = image.toComposeImageBitmap().toPixelMap()
      var changed = 0
      for (y in 0 until after.height step 4) for (x in 0 until after.width step 4) if (kotlin.math.abs(after[x, y].red - before[x, y].red) > 0.02f) changed++
      assertTrue(changed > after.width * after.height / 16 / 10, "the sheet is drawn above the page: $changed")
    }
  }

  @Test
  fun theStarOfAPageAddsItAndTakesItOutAgain() {
    SimpleGoSecurityCentre.runningTor.value = true
    SimpleGoSettingsNav.reset(SimpleGoSettingsPage.LANGUAGE)
    scene(411, 1000, { SimpleGoSettingsBoard(shown = true, bottomInset = 0.dp) {} }) { scene, frames ->
      var image = frames(40)
      save("star-off", image)
      // As high and as far from the right edge as the chevron is from the left
      val chevron = find(image, SimpleGo.Gold, 0f, 0f, 70f, 100f, tolerance = 0.2f)!!
      val star = find(image, SimpleGo.Gold, 341f, 0f, 411f, 100f, tolerance = 0.2f)!!
      val chevronMiddle = (chevron[1] + chevron[3]) / 2
      val starMiddle = (star[1] + star[3]) / 2
      assertTrue(kotlin.math.abs(chevronMiddle - starMiddle) <= 4f, "chevron $chevronMiddle, star $starMiddle")
      val at = Offset((star[0] + star[2]) / 2, starMiddle)
      var t = 1L
      fun tap() {
        scene.sendPointerEvent(PointerEventType.Press, at, timeMillis = t, type = PointerType.Touch)
        frames(2)
        scene.sendPointerEvent(PointerEventType.Release, at, timeMillis = t + 60, type = PointerType.Touch)
        frames(10)
        t += 1000
      }
      tap()
      assertTrue(SgFavourites.current()!!.contains(FavTarget.Settings("language")))
      image = frames(5)
      save("star-on", image)
      tap()
      assertTrue(!SgFavourites.current()!!.contains(FavTarget.Settings("language")))
    }
  }

  /** Only the copy in the Vault is cleaned: the first page and the switch say no more than that. */
  @Test
  fun theFilesTextsSpeakOfTheCopyInTheVault() {
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      val german = locale == Locale.GERMAN
      val expected = if (german) mapOf(true to "Kopien im Tresor ohne Metadaten", false to "Kopien im Tresor behalten Metadaten")
      else mapOf(true to "Vault copies without metadata", false to "Vault copies keep their metadata")
      for ((on, text) in expected) {
        SimpleGoRootSwitches.metaClean.value = on
        assertEquals(text, menu().flatMap { it.second }.first { it.first == if (german) "Dateien" else "Files" }.second)
      }
      val switchLine = s(MR.strings.sx_settings_meta_clean_subtitle, locale)
      assertTrue(switchLine.endsWith(if (german) ". Die Datei im Chat bleibt, wie sie ist." else ". The file in the chat stays as it is."), switchLine)
    }
  }

  /** The runs of the card colour down one column: one for every card of a page. */
  private fun cards(image: Image, x: Int): Int {
    val map = image.toComposeImageBitmap().toPixelMap()
    val at = (x * px).toInt()
    var runs = 0
    var length = 0
    for (y in 0 until map.height) {
      val c = map[at, y]
      val card = kotlin.math.abs(c.red - SimpleGo.Surface.red) < 0.012f && kotlin.math.abs(c.blue - SimpleGo.Surface.blue) < 0.012f
      length = if (card) length + 1 else 0
      if (length == 20) runs++
    }
    return runs
  }

  /** A removed Vault shows its switch "In use" and nothing that would do nothing. */
  @Test
  fun aRemovedVaultShowsNoSwitchOfItsOwn() {
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      for (step in SgTextStep.entries) {
        SgText.step.value = step
        for ((state, expected) in listOf(SgAppState.ACTIVE to 2, SgAppState.INSTALLED to 2, SgAppState.ABSENT to 1)) {
          SgApps.load(SgAppsRecord(mapOf(SgApps.VAULT to state)))
          SimpleGoSettingsNav.reset(SimpleGoSettingsPage.VAULT)
          scene(narrow, 2600, {
            CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) {
              SimpleGoSettingsBoard(shown = true, bottomInset = 0.dp) {}
            }
          }) { _, frames ->
            val image = frames(40)
            if (state == SgAppState.ABSENT) save("page-vault-removed-$step-${locale.language}", image)
            assertEquals(expected, cards(image, 20), "$locale, $step, $state")
          }
        }
      }
    }
  }

  /** The lower edge of the header line where there is no status bar, in pixels: 48 dp down to the line, 44 dp high. */
  private val headerBottom = (92 * px).toInt()

  private fun headerBand(image: Image): IntArray {
    val map = image.toComposeImageBitmap().toPixelMap()
    val band = IntArray(map.width * headerBottom)
    for (y in 0 until headerBottom) for (x in 0 until map.width) band[y * map.width + x] = map[x, y].let { c -> ((c.red * 255).toInt() shl 16) or ((c.green * 255).toInt() shl 8) or (c.blue * 255).toInt() }
    return band
  }

  /** A finger that moves the page up by [dp] dp and rests before it lifts, so that nothing flings. */
  private inner class Finger(private val scene: ImageComposeScene, private val frames: (Int) -> Image) {
    private var t = 1L

    private fun send(type: PointerEventType, at: Offset) {
      t += 16
      scene.sendPointerEvent(type, at, timeMillis = t, type = PointerType.Touch)
      frames(1)
    }

    fun drag(x: Float, from: Float, dp: Float) {
      send(PointerEventType.Press, Offset(x * px, from * px))
      for (i in 1..6) send(PointerEventType.Move, Offset(x * px, (from - dp * i / 6) * px))
      repeat(12) { send(PointerEventType.Move, Offset(x * px, (from - dp) * px)) }
      send(PointerEventType.Release, Offset(x * px, (from - dp) * px))
      frames(8)
      t += 1000
    }

    fun tap(x: Float, y: Float) {
      send(PointerEventType.Press, Offset(x * px, y * px))
      send(PointerEventType.Release, Offset(x * px, y * px))
      frames(8)
      t += 1000
    }
  }

  /** Title, chevron and star stand still: whatever the page is scrolled to, nothing else is drawn in their line. */
  @Test
  fun aScrolledPageHasNoRowBehindTheHeaderLine() {
    SimpleGoSecurityCentre.runningTor.value = true
    val scrolled = SimpleGoSettingsPage.entries - setOf(SimpleGoSettingsPage.CODE_HINT, SimpleGoSettingsPage.CODE_DONE)
    for (locale in listOf(Locale.ENGLISH, Locale.GERMAN)) inLocale(locale) {
      for (step in SgTextStep.entries) {
        SgText.step.value = step
        for (page in scrolled) {
          SimpleGoSettingsNav.reset(page)
          // A short screen: every page is longer than it
          scene(narrow, (260 * px).toInt(), {
            CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) {
              SimpleGoSettingsBoard(shown = true, bottomInset = 0.dp) {}
            }
          }) { scene, frames ->
            var image = frames(60)
            val atRest = headerBand(image)
            val first = image.toComposeImageBitmap().toPixelMap()
            val finger = Finger(scene, frames)
            var moved = false
            repeat(6) { i ->
              finger.drag(180f, 220f, 40f)
              image = frames(1)
              val now = image.toComposeImageBitmap().toPixelMap()
              moved = moved || (headerBottom until now.height step 3).any { y -> (0 until now.width step 3).any { x -> now[x, y] != first[x, y] } }
              assertTrue(atRest.contentEquals(headerBand(image)), "$locale, $step, $page, drag ${i + 1}: something is drawn in the header line")
            }
            assertTrue(moved, "$locale, $step, $page did not scroll")
            if (page == SimpleGoSettingsPage.MAIN || page == SimpleGoSettingsPage.TYPING) save("scrolled-${page.name.lowercase()}-$step-${locale.language}", image)
          }
        }
      }
    }
  }

  /** What has scrolled away below the header line cannot be tapped there either. */
  @Test
  fun aRowBehindTheHeaderLineIsNotTapped() {
    for (step in SgTextStep.entries) {
      SgText.step.value = step
      SimpleGoSettingsNav.reset()
      scene(narrow, (640 * px).toInt(), {
        CompositionLocalProvider(LocalDensity provides Density(px, fontScale(step))) {
          SimpleGoSettingsBoard(shown = true, bottomInset = 0.dp) {}
        }
      }) { scene, frames ->
        frames(40)
        val finger = Finger(scene, frames)
        repeat(10) { i ->
          finger.drag(180f, 600f, 50f)
          for (y in listOf(30f, 56f, 70f, 84f, 90f)) {
            finger.tap(180f, y)
            assertEquals(listOf(SimpleGoSettingsPage.MAIN), SimpleGoSettingsNav.stack.toList(), "$step, drag ${i + 1}, tap at $y dp")
          }
        }
        // Below the line the rows are tapped as ever
        var y = 100f
        while (y < 400f && SimpleGoSettingsNav.stack.size == 1) {
          finger.tap(180f, y)
          y += 20f
        }
        assertEquals(2, SimpleGoSettingsNav.stack.size, "$step: a row below the line opens its page")
      }
    }
  }
}
