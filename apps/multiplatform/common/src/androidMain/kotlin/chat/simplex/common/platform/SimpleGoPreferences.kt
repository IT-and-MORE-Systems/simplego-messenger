package chat.simplex.common.platform

/**
 * SimpleGo: the one shared preferences file of SimpleGo's own settings (built-in servers, network
 * mode, support contact, notification permission). Every SimpleGo setting outside upstream's
 * preferences is read from and written to this file.
 */
object SimpleGoPreferences {
  const val FILE = "simplego"
}
