package chat.simplex.app.setup

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import chat.simplex.app.R
import chat.simplex.app.unlock.CodeChangeCalculator
import chat.simplex.common.model.ChatController
import chat.simplex.common.model.SharedPreference
import java.util.Locale

/**
 * The language of the setup assistant and of the calculator in setup mode: German or English.
 * It is the app language of the upstream preference (Settings > Display and language), so
 * the messenger uses it too. English when nothing is stored before the setup, as on a fresh install
 * (B36). After the setup nothing stored means "Like the phone": the calculator of the calculation change
 * then follows the phone's language.
 */
object SetupLanguage {
  const val GERMAN = "de"
  const val ENGLISH = "en"

  /** The choices of the switch, in their order. */
  val CHOICES = listOf(ENGLISH to "English", GERMAN to "Deutsch")

  private val pref get() = ChatController.appPrefs.appLanguage

  /**
   * German only for a stored "de". With nothing stored it is English; with the [phone]'s language (after the
   * setup: "Like the phone"), German for a German phone, else English.
   */
  fun of(stored: String?, phone: String? = null): String = if ((stored ?: phone) == GERMAN) GERMAN else ENGLISH

  /** The language of the phone itself, whatever the app shows. */
  fun phoneLanguage(): String = Resources.getSystem().configuration.locales[0].language

  /** Changes the app language; the setup screens follow at once, their state is kept. */
  fun set(language: String) {
    pref.set(language)
  }

  /** At the commit point: with nothing stored, the messenger keeps the English of the setup. */
  fun storeDefault(stored: SharedPreference<String?> = pref) {
    if (stored.get() == null) stored.set(ENGLISH)
  }

  fun resources(context: Context, language: String): Resources {
    val conf = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
    return context.createConfigurationContext(conf).resources
  }
}

/** The setup language, observed: a change recomposes the setup screens. */
@Composable
fun setupLanguage(): String = SetupLanguage.of(
  remember { ChatController.appPrefs.appLanguage.state }.value,
  // Only the calculator of the calculation change is shown after the setup
  if (LocalContext.current is CodeChangeCalculator) SetupLanguage.phoneLanguage() else null,
)

private val LocalSetupResources = staticCompositionLocalOf<Resources?> { null }

/** Provides the texts of [setupLanguage] to [setupString] in [content]. */
@Composable
fun SetupLocale(content: @Composable () -> Unit) {
  val context = LocalContext.current
  val language = setupLanguage()
  val resources = remember(language) { SetupLanguage.resources(context, language) }
  CompositionLocalProvider(LocalSetupResources provides resources, content = content)
}

@Composable
fun setupString(@StringRes id: Int, vararg args: Any): String {
  val resources = LocalSetupResources.current ?: LocalContext.current.resources
  return if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)
}

/**
 * "English" / "Deutsch", centred in the top row of every setup screen; [light] is the variant
 * on the white calculator display.
 */
@Composable
fun LanguageSwitch(light: Boolean = false) {
  val language = setupLanguage()
  val description = setupString(R.string.setup_language)
  Row(
    Modifier
      .semantics { contentDescription = description }
      .selectableGroup()
      .background(if (light) SetupColors.LightButton else SetupColors.Card, RoundedCornerShape(14.dp))
      .padding(3.dp),
    horizontalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    for ((code, label) in SetupLanguage.CHOICES) LanguageOption(label, language == code, light) { SetupLanguage.set(code) }
  }
}

@Composable
private fun LanguageOption(label: String, selected: Boolean, light: Boolean, onClick: () -> Unit) {
  Box(
    Modifier
      .height(36.dp)
      .defaultMinSize(minWidth = 84.dp)
      .clip(RoundedCornerShape(11.dp))
      .background(if (selected) SetupColors.Gold else Color.Transparent)
      .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
      .padding(horizontal = 14.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(
      label,
      style = setupTextStyle(
        14,
        when {
          selected -> SetupColors.OnGold
          light -> SetupColors.LightSecondary
          else -> SetupColors.Secondary
        },
        FontWeight.SemiBold
      )
    )
  }
}
