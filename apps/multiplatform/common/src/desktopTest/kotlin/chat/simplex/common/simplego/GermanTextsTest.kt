package chat.simplex.common.simplego

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The German texts of SimpleGo address the user with "du", never "Sie" (B35d).
 * Every SimpleX Chat release brings new German texts with "Sie", so this test stays.
 * The desktop's own German file is not read here.
 */
class GermanTextsTest {
  private class Texts(val german: String, val english: String)

  // Paths from the module directory, the working directory of the test task
  private val files = listOf(
    Texts("src/commonMain/moko-resources/de/strings.xml", "src/commonMain/moko-resources/base/strings.xml"),
    Texts("../android/src/main/res/values-de/setup_strings.xml", "../android/src/main/res/values/setup_strings.xml"),
    Texts("../android/src/main/res/values-de/code_change_strings.xml", "../android/src/main/res/values/code_change_strings.xml"),
  )

  /** Texts in which a capital "Sie" does not mean the user, by name. */
  private val notTheUser = mapOf(
    "receipts_section_description_1" to "\"Sie\" are the settings, which can be overridden",
    "sx_vault_earlier_notes_hint" to "\"Sie\" are the earlier notes, which stay where they were",
  )

  /** SimpleX's German texts whose placeholders differ from the English ones, by name. */
  private val otherPlaceholders = emptyMap<String, String>()

  private val formal = Regex("""(?<!\p{L})(Sie|Ihnen|Ihr(?:e|em|en|er|es)?|Ihrerseits|Ihret\p{L}+)(?!\p{L})""")

  private val placeholder = Regex("""%%|%(\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?([sdfSDF])""")

  private fun strings(path: String): Map<String, String> {
    val elements = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path)).getElementsByTagName("string")
    return (0 until elements.length)
      .map { elements.item(it) as Element }
      // the escapes of the resources would glue a letter to the next word: "\nSie"
      .associate { it.getAttribute("name") to it.textContent.replace("\\n", " ").replace("\\t", " ") }
  }

  /** The arguments of a text as (position, type), so that "%1$s %2$s" and "%s %s" are the same. */
  private fun arguments(text: String): List<String> {
    var next = 0
    return placeholder.findAll(text)
      .filter { it.value != "%%" }
      .map { m -> (m.groupValues[1].dropLast(1).toIntOrNull() ?: ++next).toString() + m.groupValues[2].lowercase() }
      .sorted()
      .toList()
  }

  @Test
  fun germanTextsSayDu() {
    val texts = files.map { it.german to strings(it.german) }
    val wrong = texts.flatMap { (path, strings) ->
      strings.filter { (name, text) -> name !in notTheUser && formal.containsMatchIn(text) }
        .map { (name, text) -> "$name in $path: $text" }
    }
    assertTrue(wrong.isEmpty(), "German texts that say \"Sie\" (the user is addressed with \"du\"):\n" + wrong.joinToString("\n"))
    val stale = notTheUser.keys.filter { name -> texts.none { (_, strings) -> strings[name]?.let(formal::containsMatchIn) == true } }
    assertTrue(stale.isEmpty(), "Exceptions that no text needs any more: $stale")
  }

  @Test
  fun germanTextsHaveTheEnglishPlaceholders() {
    val wrong = files.flatMap { file ->
      val english = strings(file.english)
      val german = strings(file.german)
      assertTrue(german.isNotEmpty(), "No texts read from ${file.german}")
      german.mapNotNull { (name, text) ->
        val original = english[name]
        if (original == null || name in otherPlaceholders || arguments(text) == arguments(original)) null
        else "$name in ${file.german}: ${arguments(text)}, English ${arguments(original)}"
      }
    }
    assertTrue(wrong.isEmpty(), "German texts with other placeholders than the English ones:\n" + wrong.joinToString("\n"))
  }
}
