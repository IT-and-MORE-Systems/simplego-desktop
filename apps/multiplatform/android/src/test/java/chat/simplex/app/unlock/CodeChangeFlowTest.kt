package chat.simplex.app.unlock

import chat.simplex.app.unlock.CodeChangeFlow.Hint
import chat.simplex.app.unlock.CodeChangeFlow.Outcome
import chat.simplex.app.unlock.CodeChangeFlow.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Only made-up codes. */
class CodeChangeFlowTest {
  private val current = "123456+654321"
  private val activationCode = "111111*222222"
  private val strong = "987654-456789"
  private val weak = "12+34"

  private var stored: String? = null
  private var failStore = false

  private fun flow(activationExists: Boolean = true) = CodeChangeFlow(
    verifyCurrent = { it == current },
    isActivationCode = { activationExists && it == activationCode },
    setCode = { if (failStore) throw IOException("disk full") else stored = it }
  )

  private fun assertRejected(hint: Hint, outcome: Outcome) {
    assertTrue("$outcome", outcome is Outcome.Rejected)
    assertEquals(hint, (outcome as Outcome.Rejected).hint)
  }

  @Test
  fun happyPath() {
    val f = flow()
    assertEquals(Outcome.Accepted, f.enter(current))
    assertEquals(Step.NEW, f.step)
    assertEquals(Outcome.Accepted, f.enter(strong))
    assertEquals(Step.CONFIRM, f.step)
    assertNull(stored)
    assertEquals(Outcome.Done, f.enter(strong))
    assertEquals(Step.DONE, f.step)
    assertEquals(strong, stored)
  }

  @Test
  fun wrongCurrentCode() {
    val f = flow()
    assertRejected(Hint.WRONG, f.enter("222222+333333"))
    assertEquals(Step.CURRENT, f.step)
    // No counter and no delay: the right code still works at once
    assertRejected(Hint.WRONG, f.enter("222222+333334"))
    assertEquals(Outcome.Accepted, f.enter(current))
  }

  @Test
  fun formulasThatAreNoCodeStay() {
    val f = flow()
    for (formula in listOf("", "5+3", "1234", "12+", "1.5+12", "0123+4567", "12+34+56")) assertEquals(formula, Outcome.Invalid, f.enter(formula))
    assertEquals(Step.CURRENT, f.step)
    f.enter(current)
    assertEquals(Outcome.Invalid, f.enter("5+3"))
    assertEquals(Step.NEW, f.step)
  }

  @Test
  fun theCurrentCodeIsRefusedAsNewCode() {
    val f = flow()
    f.enter(current)
    assertRejected(Hint.SAME, f.enter(current))
    assertEquals(Step.NEW, f.step)
  }

  @Test
  fun theActivationCodeIsRefusedWhileItsRecordExists() {
    val f = flow()
    f.enter(current)
    assertRejected(Hint.ACTIVATION, f.enter(activationCode))
    val g = flow(activationExists = false)
    g.enter(current)
    assertEquals(Outcome.Accepted, g.enter(activationCode))
  }

  @Test
  fun weakCodeAsksFirst() {
    val f = flow()
    f.enter(current)
    assertEquals(Outcome.Weak, f.enter(weak))
    assertEquals(Step.NEW, f.step)
    // "Längeren Code wählen"
    f.dropWeak()
    assertEquals(Outcome.Invalid, f.keepWeak())
    assertEquals(Step.NEW, f.step)
    // "Trotzdem diesen Code verwenden"
    assertEquals(Outcome.Weak, f.enter(weak))
    assertEquals(Outcome.Accepted, f.keepWeak())
    assertEquals(Step.CONFIRM, f.step)
    assertEquals(Outcome.Done, f.enter(weak))
    assertEquals(weak, stored)
  }

  @Test
  fun mismatchStaysAtTheConfirmation() {
    val f = flow()
    f.enter(current)
    f.enter(strong)
    assertRejected(Hint.MISMATCH, f.enter("987654-456788"))
    assertEquals(Step.CONFIRM, f.step)
    assertNull(stored)
    assertEquals(Outcome.Done, f.enter(strong))
  }

  @Test
  fun abortAtEveryStepChangesNothing() {
    for (steps in 0..2) {
      stored = null
      val f = flow()
      if (steps >= 1) f.enter(current)
      if (steps >= 2) f.enter(strong)
      f.clear()
      assertNull(stored)
      // After an abort the remembered codes are gone: the confirmation matches nothing
      if (steps == 2) assertRejected(Hint.MISMATCH, f.enter(strong))
      assertNull(stored)
    }
  }

  @Test
  fun failedStoreChangesNothing() {
    val f = flow()
    f.enter(current)
    f.enter(strong)
    failStore = true
    assertEquals(Outcome.Failed, f.enter(strong))
    assertNull(stored)
  }
}
