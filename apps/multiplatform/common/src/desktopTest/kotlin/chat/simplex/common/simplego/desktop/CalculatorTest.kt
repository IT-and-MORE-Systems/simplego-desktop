package chat.simplex.common.simplego.desktop

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.math.abs
import kotlin.test.*

class CalculatorTest {
  private fun eval(e: String, deg: Boolean = true) = CalculatorEngine.evaluate(e, deg)
  private fun near(expected: Double, actual: Double?) = assertTrue(actual != null && abs(expected - actual) < 1e-9, "$expected != $actual")

  @Test
  fun itReallyCalculates() {
    near(48.0, eval("12×4"))
    near(1630.0, eval("1250+380"))
    near(32.0, eval("96÷3"))
    near(-5.0, eval("3−8"))
    near(14.0, eval("2+3×4"))
    near(20.0, eval("(2+3)×4"))
    near(1024.0, eval("2^10"))
    // ^ binds to the right, a unary minus after it
    near(512.0, eval("2^3^2"))
    near(0.5, eval("2^−1"))
    near(0.25, eval("25%"))
    near(144.0, eval("12²"))
    near(120.0, eval("5!"))
    near(12.0, eval("√(144)"))
    near(1.5, eval("1,5"))
    near(Math.PI, eval("π"))
    near(Math.E, eval("e"))
    near(1.0, eval("sin(90)"))
    near(1.0, eval("sin(π÷2)", deg = false))
    near(0.0, eval("cos(90)"))
    near(1.0, eval("tan(45)"))
    near(2.0, eval("log(100)"))
    near(1.0, eval("ln(e)"))
    // an open bracket closes at the end
    near(6.0, eval("2×(1+2"))
  }

  @Test
  fun whatIsNotACalculationHasNoResult() {
    for (e in listOf("", "+", "2+", "1÷0", "√(−1)", "171!", "2,5!", "abc", "2)")) assertNull(eval(e), e)
  }

  @Test
  fun resultsAreWrittenAsTheDesignFileWritesThem() {
    assertEquals("48", CalculatorEngine.format(48.0))
    assertEquals("0,3", CalculatorEngine.format(eval("0,1+0,2")))
    assertEquals("−5", CalculatorEngine.format(-5.0))
    assertEquals("0,3333333333", CalculatorEngine.format(1.0 / 3))
    assertEquals("777777", CalculatorEngine.format(eval("123456+654321")))
    assertEquals("Error", CalculatorEngine.format(null))
    assertTrue(CalculatorEngine.format(eval("2^80")).contains("e+"))
  }

  @Test
  fun theKeysAndTheHistory() {
    val c = CalculatorState()
    val given = mutableListOf<String>()
    c.onEquals = { given += it }
    for (k in listOf("1", "2", "×", "4")) c.press(k)
    assertEquals("12×4", c.display)
    c.press("=")
    assertEquals("48", c.display)
    assertEquals("12×4 =", c.upperLine)
    assertEquals(listOf(HistoryEntry("12×4", "48")), c.history)
    assertEquals(listOf("12×4"), given)
    // a wrong calculation only shakes
    c.press("2")
    c.press("+")
    c.press("=")
    assertEquals(1, c.shakes)
    assertEquals("2+", c.display)
    c.press("⌫")
    c.press("⌫")
    c.press("sin")
    assertEquals("sin(", c.display)
    c.press("⌫")
    assertEquals("", c.expr)
    c.press("( )")
    c.press("( )")
    assertEquals("()", c.expr)
    c.press("C")
    assertEquals("0", c.display)
    // memory
    for (k in listOf("5", "M+")) c.press(k)
    assertEquals(5.0, c.memory)
    c.press("C")
    c.press("MR")
    assertEquals("5", c.expr)
    c.press("MC")
    assertNull(c.memory)
    // 1/x and +/−
    c.press("1/x")
    assertEquals("1÷(5)", c.expr)
    c.press("C")
    c.press("4")
    c.press("+/−")
    assertEquals("−(4)", c.expr)
    c.press("+/−")
    assertEquals("4", c.expr)
    // at most six lines of history
    repeat(8) {
      c.press("C")
      c.press("$it")
      c.press("=")
    }
    assertEquals(CalculatorState.HISTORY_SIZE, c.history.size)
    c.clearHistory()
    assertTrue(c.history.isEmpty())
  }

  @Test
  fun theCodeLeavesTheHistoryWhenItOpensTheMessenger() {
    val c = CalculatorState()
    for (ch in "12+34") c.press(ch.toString())
    c.press("=")
    // the result shows at once, as for any calculation
    assertEquals("46", c.display)
    c.forget("12+34")
    assertTrue(c.history.isEmpty())
    assertEquals("0", c.display)
    assertEquals("", c.upperLine)
  }

  @Test
  fun theKeyboardAsTheDesignFileMapsIt() {
    val c = CalculatorState()
    assertEquals("7", c.keyOf("7"))
    assertEquals("×", c.keyOf("*"))
    assertEquals("×", c.keyOf("x"))
    assertEquals("÷", c.keyOf("/"))
    assertEquals("÷", c.keyOf(":"))
    assertEquals("−", c.keyOf("-"))
    assertEquals("=", c.keyOf("Enter"))
    assertEquals("⌫", c.keyOf("Backspace"))
    assertEquals("C", c.keyOf("Delete"))
    assertEquals(",", c.keyOf("."))
    assertEquals("( )", c.keyOf("("))
    assertNull(c.keyOf("q"))
    assertNull(c.keyOf("Escape"))
  }

  @Test
  fun theSettingsCodeChangeChecksTheCurrentCode() = runBlocking {
    val finished = CompletableDeferred<String>()
    val e = CodeEntry(
      listOf(CodeStep.CURRENT, CodeStep.NEW, CodeStep.CONFIRM), this,
      verify = { it == "123456+654321" },
      finish = { finished.complete(it); true },
      pause = {},
    )
    fun type(s: String) {
      for (ch in s) e.press(ch.toString())
      e.press("=")
    }
    type("123456×654321")
    while (e.busy) yield()
    assertEquals(CodeMessage.WRONG, e.message)
    assertEquals("", e.display())
    type("123456+654321")
    while (e.step != CodeStep.NEW) yield()
    // the current code is not a new one
    type("123456+654321")
    assertEquals(CodeMessage.SAME, e.message)
    type("654321−123456")
    while (e.step != CodeStep.CONFIRM) yield()
    type("654321−123456")
    assertEquals("654321-123456", finished.await())
    while (!e.done) yield()
    // keys do nothing afterwards
    e.press("1")
    assertEquals("", e.display())
    assertFalse(e.canGoBack(), "written: no way back")
  }

  @Test
  fun switchingOffAsksForTheCurrentCodeOnly() = runBlocking {
    var given: String? = null
    val e = CodeEntry(listOf(CodeStep.CURRENT), this, verify = { it == "48+73" }, finish = { given = it; true }, pause = {})
    for (ch in "48+73") e.press(ch.toString())
    assertEquals("", e.display(), "the current code is not shown, not even as dots")
    e.press("=")
    while (!e.done) yield()
    assertEquals("48+73", given)
  }

  @Test
  fun aCodeThatCouldNotBeWrittenSaysSo() = runBlocking {
    val e = CodeEntry(listOf(CodeStep.NEW, CodeStep.CONFIRM), this, verify = { false }, finish = { false }, pause = {})
    for (ch in "123456+654321") e.press(ch.toString())
    e.press("=")
    while (e.step != CodeStep.CONFIRM) yield()
    for (ch in "123456+654321") e.press(ch.toString())
    e.press("=")
    while (e.flash) yield()
    while (e.message != CodeMessage.FAILED) yield()
    assertFalse(e.done)
  }

  @Test
  fun theLauncherEntrySaysCalculator() {
    val entry = CalculatorLauncher.entry("/opt/simplego/messenger/bin/simplego-messenger %u", "/home/u/.local/share/icons/hicolor/192x192/apps/simplego-messenger-calculator.png")
    assertTrue(entry.startsWith("[Desktop Entry]\n"))
    assertTrue("Name=Calculator\n" in entry)
    assertTrue("Name[de]=Rechner\n" in entry)
    assertTrue("Exec=/opt/simplego/messenger/bin/simplego-messenger %u\n" in entry)
    assertTrue("StartupWMClass=simplego-messenger\n" in entry)
    assertTrue("Icon=/home/u/.local/share/icons/hicolor/192x192/apps/simplego-messenger-calculator.png\n" in entry)
    assertFalse(entry.contains("SimpleGo"))
    assertEquals("/opt/x/bin/simplego-messenger %u", CalculatorLauncher.execOf("[Desktop Entry]\nName=SimpleGo\nExec=/opt/x/bin/simplego-messenger %u\n"))
    assertNull(CalculatorLauncher.execOf("[Desktop Entry]\nName=SimpleGo\n"))
    assertNull(CalculatorLauncher.execOf(null))
  }

  @Test
  fun theCompositionScalesWithTheWindowUpTo135() {
    assertEquals(1f, CalculatorLayout.scale(1280f, 800f))
    assertEquals(1.35f, CalculatorLayout.scale(1920f, 1080f))
    assertEquals(0.9f, CalculatorLayout.scale(1280f, 720f))
  }
}
