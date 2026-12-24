package chat.simplex.app.unlock

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import chat.simplex.common.simplego.text.SgText
import chat.simplex.common.simplego.text.SgTextStep

/**
 * B35b: the text size the user chose, per profile root in the root's sealed record ([RootState.textStep]), never
 * in plain preferences. [session] is null while locked. Settings > Appearance > Text size stores it (B36); while
 * nothing is chosen the messenger follows Android's font size ([SgTextStep.inForce]).
 */
class TextStepSetting(private val roots: ProfileRoots, private val session: () -> OpenRoot?) {
  /** The user's own choice in the open root, or null if there is none. */
  fun chosen(): SgTextStep? = synchronized(roots) {
    val s = session() ?: return null
    SgTextStep.byCode(roots.readState(s.index, s.databaseKey)?.textStep ?: 0)
  }

  /** True if [step] (null: not chosen) was stored in the open root. */
  fun set(step: SgTextStep?): Boolean = synchronized(roots) {
    val s = session() ?: return false
    val state = roots.readState(s.index, s.databaseKey) ?: RootState()
    roots.writeState(s.index, s.databaseKey, state.copy(textStep = step?.code ?: 0))
    true
  }
}

/**
 * The font scale of the messenger's activity: the factor of the step in force instead of Android's font size, so
 * that everything the activity shows follows it, native fields and windows of their own (dialogs, dropdown menus)
 * too. The calculator and the setup assistant are other activities and keep Android's.
 */
object MessengerTextSize {
  /** Android's own font size, from the system's settings: the activity's configuration carries the messenger's. */
  fun systemFontScale(context: Context): Float = Settings.System.getFloat(context.contentResolver, Settings.System.FONT_SCALE, 1f)

  /**
   * Puts the step in force in an [activity] that is there, without making it anew (B36): its resources get the
   * font scale of the step and its views are told, so that every text follows in the next frame.
   */
  @Suppress("DEPRECATION")
  fun apply(activity: Activity, chosen: SgTextStep?) {
    val step = SgTextStep.inForce(chosen, systemFontScale(activity))
    val resources = activity.resources
    val conf = Configuration(resources.configuration).apply { fontScale = step.factor }
    resources.updateConfiguration(conf, resources.displayMetrics)
    SgText.step.value = step
    activity.window?.decorView?.dispatchConfigurationChanged(conf)
  }

  /** Puts the step in force and returns what the activity overrides in its configuration. */
  fun override(context: Context, chosen: SgTextStep?): Configuration {
    val step = SgTextStep.inForce(chosen, systemFontScale(context))
    SgText.step.value = step
    return Configuration().apply { fontScale = step.factor }
  }
}
