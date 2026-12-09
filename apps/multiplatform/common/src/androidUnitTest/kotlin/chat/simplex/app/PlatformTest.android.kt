package chat.simplex.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import chat.simplex.common.platform.androidAppContext
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Android unit tests of the shared code run with Robolectric's application as the app's
 * context ([androidAppContext]), as the app sets it in SimplexApp.onCreate. SDK 34, as the tests
 * of the android module.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
actual abstract class PlatformTest actual constructor() {
  @Before
  fun setUpAppContext() {
    androidAppContext = ApplicationProvider.getApplicationContext()
  }
}
