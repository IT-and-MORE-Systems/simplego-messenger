package chat.simplex.common.simplego.text

import chat.simplex.common.simplego.text.SgTextStep.*
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The text size of template release 2, section 3: the table, the step in force, what is derived, and a name that is too long. */
class SgTextSizesTest {
  /** The table "Phone, Android, in u" as the template has it: Small, Normal, Large, Extra large. */
  private val table = mapOf(
    SgTextSize.LIST_NAME to listOf(16f, 19f, 22f, 25f),
    SgTextSize.PREVIEW to listOf(14f, 17f, 19f, 22f),
    SgTextSize.TIME to listOf(12f, 14f, 16f, 18f),
    SgTextSize.ROW_HEIGHT to listOf(64f, 76f, 88f, 100f),
    SgTextSize.PORTRAIT to listOf(38f, 46f, 52f, 58f),
    SgTextSize.MESSAGE to listOf(15f, 18f, 21f, 24f),
    SgTextSize.BUBBLE_INFO to listOf(11f, 13f, 15f, 16f),
    SgTextSize.HEADER_TITLE to listOf(24f, 25f, 27f, 29f),
    SgTextSize.CONNECTION to listOf(12f, 13f, 14f, 15f),
    SgTextSize.TILE_LABEL to listOf(13f, 14f, 15f, 16f),
    SgTextSize.CELL_NAME to listOf(15f, 17f, 19f, 20f),
    SgTextSize.CELL_STATUS to listOf(12f, 13f, 15f, 16f),
    SgTextSize.FOLD_LINE to listOf(46f, 50f, 54f, 58f),
  )

  private fun near(expected: Float, actual: Float, what: String = "") = assertTrue(abs(expected - actual) < 0.001f, "$what: $expected, was $actual")

  @Test
  fun everyValueOfTheTable() {
    assertEquals(SgTextSize.entries.toSet(), table.keys)
    for ((size, values) in table) assertEquals(values, SgTextStep.entries.map { size.at(it) }, size.name)
  }

  @Test
  fun theFactorOfEveryStep() {
    near(16f / 19f, SMALL.factor)
    assertEquals(1f, NORMAL.factor)
    near(22f / 19f, LARGE.factor)
    near(25f / 19f, EXTRA_LARGE.factor)
  }

  @Test
  fun withoutAChoiceTheStepFollowsAndroid() {
    val expected = mapOf(0.85f to NORMAL, 1.0f to NORMAL, 1.15f to LARGE, 1.29f to LARGE, 1.3f to EXTRA_LARGE, 2.0f to EXTRA_LARGE)
    for ((scale, step) in expected) assertEquals(step, SgTextStep.inForce(null, scale), "$scale")
  }

  @Test
  fun aChoiceCountsWhateverAndroidSays() {
    for (chosen in SgTextStep.entries) for (scale in listOf(0.85f, 1.0f, 1.15f, 1.29f, 1.3f, 2.0f)) {
      assertEquals(chosen, SgTextStep.inForce(chosen, scale))
    }
  }

  @Test
  fun theCodesOfTheRecordAreFixed() {
    assertEquals(listOf(1, 2, 3, 4), SgTextStep.entries.map { it.code })
    for (s in SgTextStep.entries) assertEquals(s, SgTextStep.byCode(s.code))
    assertNull(SgTextStep.byCode(0), "not chosen")
    assertNull(SgTextStep.byCode(9))
  }

  @Test
  fun aNameStepsDownAndIsCutOnlyBelowTheLeast() {
    assertEquals(19f, SgFit.size(19f) { true })
    val stepped = SgFit.size(20f) { it <= 17f }
    assertTrue(stepped <= 17f && stepped > 16.5f, "the largest size that fits, was $stepped")
    assertEquals(20f * 0.75f, SgFit.size(20f) { false }, "never below three quarters")
    // Each size tried is smaller than the one before, and none is below the least
    val tried = mutableListOf<Float>()
    SgFit.size(25f) { tried += it; false }
    assertEquals(tried.sortedDescending(), tried)
    assertTrue(tried.all { it >= 25f * SgFit.LEAST })
  }

  @Test
  fun theRowOfTheSmallSizes() {
    for (step in listOf(SMALL, NORMAL)) {
      val r = SgRowLayout(step)
      assertTrue(r.timeTop < r.height / 2, "the time beside the name")
      assertTrue(!r.timeOnSecondLine)
      assertEquals(SgRowLayout.RIGHT, r.previewRight(arrow = false))
      assertEquals(44f, r.previewRight(arrow = true), "the preview ends before the arrow")
      // The arrow stands under the time, its centre on the centre of the preview line
      near(r.previewTop + SgTextSize.PREVIEW.at(step) * SgRowLayout.PREVIEW_LINE / 2, r.arrowTop + SgRowLayout.ARROW / 2)
      // The name ends before the time, with or without the arrow
      assertEquals(SgRowLayout.RIGHT, r.nameRight(arrow = true))
      assertEquals(SgRowLayout.RIGHT, r.nameRight(arrow = false))
    }
    val n = SgRowLayout(NORMAL)
    assertEquals(68f, n.textLeft)
    assertEquals(15f, n.portraitTop)
    near(38f - 19f * 1.32f, n.nameTop)
    assertEquals(39f, n.previewTop)
  }

  @Test
  fun theRowOfTheLargeSizes() {
    for (step in listOf(LARGE, EXTRA_LARGE)) {
      val r = SgRowLayout(step)
      assertTrue(r.timeTop > r.height / 2, "the time on the second line")
      assertTrue(r.timeOnSecondLine)
      assertEquals(r.previewRight(arrow = false), r.previewRight(arrow = true), "the preview keeps clear of the time, arrow or not")
      // The arrow ends the name's line, centred on it, and the name makes room for it
      near(r.nameTop + SgTextSize.LIST_NAME.at(step) * SgRowLayout.NAME_LINE / 2, r.arrowTop + SgRowLayout.ARROW / 2)
      assertEquals(36f, r.nameRight(arrow = true))
      assertEquals(SgRowLayout.RIGHT, r.nameRight(arrow = false))
    }
    val x = SgRowLayout(EXTRA_LARGE)
    assertEquals(80f, x.textLeft)
    assertEquals(21f, x.portraitTop)
    assertEquals(53f, x.timeTop)
    assertEquals(104f, x.previewRight(arrow = true))
  }

  @Test
  fun aRowHoldsItsTwoLinesAtEveryStep() {
    for (step in SgTextStep.entries) {
      val r = SgRowLayout(step)
      assertTrue(r.nameTop >= 0f, "$step")
      assertTrue(r.previewTop + SgTextSize.PREVIEW.at(step) * SgRowLayout.PREVIEW_LINE <= r.height, "$step")
      // The arrow lies inside the row, and its tap area is as wide at every step
      assertTrue(r.arrowTop >= 0f && r.arrowTop + SgRowLayout.ARROW <= r.height, "$step")
    }
  }

  @Test
  fun whatTheTemplateDerives() {
    assertEquals(listOf(21f, 23f, 25f, 27f), SgTextStep.entries.map(SgDerivedSize::badge))
    assertEquals(listOf(12f, 13f, 15f, 17f), SgTextStep.entries.map(SgDerivedSize::badgeText))
    assertEquals(listOf(11f, 12f, 14f, 16f), SgTextStep.entries.map(SgDerivedSize::memberCount))
    assertEquals(listOf(11f, 12f, 13f, 14f), SgTextStep.entries.map(SgDerivedSize::encryptionLine))
    assertEquals(listOf(11f, 12f, 14f, 15f), SgTextStep.entries.map(SgDerivedSize::cellTechnical))
    assertEquals(listOf(14f, 15f, 17f, 18f), SgTextStep.entries.map(SgDerivedSize::action))
  }
}
