package chat.simplex.common.platform

import android.app.Activity
import android.content.pm.ActivityInfo

/**
 * SimpleGo: the messenger is portrait only (Sascha, 2026-11-26). Only the full-screen photo and
 * video viewer may rotate: while it is open the activity follows the sensor (and the user's
 * rotation lock); when it closes, portrait is restored. The calculator keeps the rotation of the
 * original calculator and is not affected.
 *
 * The state outlives the activity: a rotation while the viewer is open recreates the activity,
 * and the new one must start with the rotation the viewer allowed, or it would turn back to
 * portrait and start over. Main thread only.
 */
object MessengerOrientation {
  private var viewerOpen = false

  /** The orientation the messenger asks for now. */
  val requested: Int
    get() = if (viewerOpen) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

  fun apply(activity: Activity) {
    if (activity.requestedOrientation != requested) activity.requestedOrientation = requested
  }

  fun viewerOpened(activity: Activity) {
    viewerOpen = true
    apply(activity)
  }

  /** The viewer left the screen. A recreation by a rotation is not a close: the viewer comes back with the new activity. */
  fun viewerClosed(activity: Activity) {
    if (activity.isChangingConfigurations) return
    viewerOpen = false
    apply(activity)
  }
}
