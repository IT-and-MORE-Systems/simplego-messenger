package chat.simplex.app

import chat.simplex.common.views.helpers.getLinkPreview
import kotlinx.coroutines.runBlocking
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The phone (B21b) fetches no link preview: no request leaves the app for a link in a message. */
class SimpleGoLinkPreviewPhoneTest : PlatformTest() {
  /** A local server counts the connections it accepts; the preview of a link to it must not make one. */
  @Test
  fun noPreviewRequestIsMadeOnThePhone() {
    ServerSocket(0).use { server ->
      val accepted = AtomicInteger(0)
      val acceptor = thread(isDaemon = true) {
        try {
          while (true) {
            server.accept().use { s ->
              accepted.incrementAndGet()
              // Read the whole request first: closing a socket with unread request data resets the
              // connection, and the HTTP client then retries once, which counted a second connection
              val reader = s.getInputStream().bufferedReader()
              while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
              }
              s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            }
          }
        } catch (_: Exception) {
          // closed at the end of the test
        }
      }
      val url = "http://127.0.0.1:${server.localPort}/page"
      assertNull(runBlocking { getLinkPreview(url) })
      Thread.sleep(300)
      assertEquals(0, accepted.get(), "the preview made a request")

      // The counter does count: a request of the test itself arrives
      URL(url).openConnection().apply { connectTimeout = 2000; readTimeout = 2000 }.getInputStream().use { it.readBytes() }
      val deadline = System.currentTimeMillis() + 2000
      while (accepted.get() == 0 && System.currentTimeMillis() < deadline) Thread.sleep(20)
      assertEquals(1, accepted.get())
      server.close()
      acceptor.join(1000)
    }
  }
}
