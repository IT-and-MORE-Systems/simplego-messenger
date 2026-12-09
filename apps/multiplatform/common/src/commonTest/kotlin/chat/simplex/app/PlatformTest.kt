package chat.simplex.app

/**
 * The base of the shared tests that need the platform: on Android they run with a test context
 * (Robolectric), so strings, the theme and the preferences resolve as in the app; on the desktop
 * nothing is needed.
 */
expect abstract class PlatformTest()
