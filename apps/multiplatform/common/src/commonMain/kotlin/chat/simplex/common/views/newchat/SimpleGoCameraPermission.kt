package chat.simplex.common.views.newchat

/**
 * SimpleGo: when the QR scanner asks for the camera (B27b). Android's question comes by itself only
 * the first time a scanner opens; after that the page opens without it and shows the button
 * "Enable camera access" as the one way to allow the camera later. The button asks Android while
 * Android still shows its question (never asked, or it would explain why after a refusal), and
 * otherwise opens the app's page in the Android settings.
 */
internal object SimpleGoCameraPermission {
  enum class Allow { ASK, SETTINGS }

  /** Whether the scanner asks by itself when it opens: only if the camera was never asked for. */
  fun asksOnOpen(granted: Boolean, askedBefore: Boolean): Boolean = !granted && !askedBefore

  /** What "Enable camera access" does; [rationale] is Android's shouldShowRequestPermissionRationale. */
  fun allowAction(askedBefore: Boolean, rationale: Boolean): Allow =
    if (!askedBefore || rationale) Allow.ASK else Allow.SETTINGS
}
