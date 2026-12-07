package chat.simplex.app.setup

import chat.simplex.common.simplego.unlock.CalculatorCode
import org.junit.Assert.*
import org.junit.Test

/** The code entry of the setup assistant's file mode. */
class FileCodeInputTest {
  @Test
  fun theCodeEntryTakesWhatCanBecomeAnActivationCode() {
    var code = ""
    for (c in "784822x583218") code = FileCodeInput.accept(code + c) ?: code
    assertEquals("784822*583218", code)
    assertTrue(CalculatorCode.isActivationCode(code))
    assertEquals(Triple("784822", '*', "583218"), FileCodeInput.parts(code))
    assertEquals("×", FileCodeInput.shown('*'))
    assertEquals("÷", FileCodeInput.shown(FileCodeInput.parts(FileCodeInput.accept("784822:5")!!).second!!))
    // Not taken: a leading zero, an operator before six digits, a seventh digit, a second operator
    assertNull(FileCodeInput.accept("0"))
    assertNull(FileCodeInput.accept("7848+"))
    assertNull(FileCodeInput.accept("7848221"))
    assertNull(FileCodeInput.accept("784822+5+"))
    assertNull(FileCodeInput.accept("784822+0"))
    assertEquals("", FileCodeInput.accept(""))
  }
}
