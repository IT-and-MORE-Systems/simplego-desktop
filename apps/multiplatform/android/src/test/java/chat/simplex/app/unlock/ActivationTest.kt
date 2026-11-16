package chat.simplex.app.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ActivationTest {
  @get:Rule
  val tmp = TemporaryFolder()

  private class FakeCipher : RecordCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray = byteArrayOf(7) + plaintext.map { (it.toInt() xor 0x5a).toByte() }
    override fun decrypt(ciphertext: ByteArray): ByteArray {
      require(ciphertext[0] == 7.toByte())
      return ciphertext.drop(1).map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
    }
  }

  // Small Argon2id parameters: the tests check the logic, not the cost
  private fun activationStore(file: File = File(tmp.root, "activation")) =
    UnlockCodeStore(file, FakeCipher(), UnlockCodeHasher(BcArgon2id, memoryKiB = 1024, iterations = 1), UnlockCode::isActivationCode)

  @Test
  fun activationCodeHasTheFullFormat() {
    assertTrue(UnlockCode.isActivationCode("482917+305186"))
    assertTrue(UnlockCode.isActivationCode("482917-305186"))
    assertTrue(UnlockCode.isActivationCode("482917*305186"))
    assertTrue(UnlockCode.isActivationCode("482917/305186"))
    assertFalse(UnlockCode.isActivationCode("48291+305186"))
    assertFalse(UnlockCode.isActivationCode("482917+30518"))
    assertFalse(UnlockCode.isActivationCode("4829+3051"))
    assertFalse(UnlockCode.isActivationCode("082917+305186"))
    assertFalse(UnlockCode.isActivationCode("482917+005186"))
    assertFalse(UnlockCode.isActivationCode("4829170+305186"))
    assertFalse(UnlockCode.isActivationCode("482917^305186"))
    assertFalse(UnlockCode.isActivationCode(""))
  }

  @Test
  fun normalizesTheAsciiOfTheDeliveryCommand() {
    assertEquals("482917*305186", UnlockCode.normalize("482917*305186"))
    assertEquals("482917*305186", UnlockCode.normalize("482917x305186"))
    assertEquals("482917*305186", UnlockCode.normalize("482917X305186"))
    assertEquals("482917/305186", UnlockCode.normalize("482917:305186"))
    assertEquals("482917/305186", UnlockCode.normalize("482917/305186"))
    assertEquals("482917-305186", UnlockCode.normalize(" 482917 - 305186 "))
  }

  @Test
  fun storeAcceptsOnlyItsFormat() {
    val store = activationStore()
    try {
      store.setCode("4829+3051")
      throw AssertionError("a short code must not be accepted as activation code")
    } catch (e: IllegalArgumentException) {
      // expected
    }
    assertFalse(store.hasCode())
    store.setCode("482917*305186")
    assertTrue(store.hasCode())
    assertTrue(store.verify("482917*305186"))
    assertFalse(store.verify("482917*305187"))
    // A personal code of another format is never checked against it
    assertFalse(store.verify("4829*3051"))
    assertTrue(store.clear())
    assertFalse(store.hasCode())
    assertTrue(store.clear())
  }

  @Test
  fun activateStoresAndReplacesTheRecordWhileTheSetupIsOpen() {
    val store = activationStore()
    var setupDone = false
    val commands = ActivationCommands(store) { setupDone }
    assertEquals(mapOf("activation" to "no", "setup" to "open"), commands.status())

    assertEquals(ActivationCommands.OK, commands.activate("482917x305186"))
    assertEquals(mapOf("activation" to "yes", "setup" to "open"), commands.status())
    assertTrue(store.verify("482917*305186"))

    // A second call replaces a mistyped code
    assertEquals(ActivationCommands.OK, commands.activate("482917:305186"))
    assertTrue(store.verify("482917/305186"))
    assertFalse(store.verify("482917*305186"))

    // Refused once the setup is done; the record is not touched
    setupDone = true
    assertEquals(ActivationCommands.ERROR_SETUP_DONE, commands.activate("111111+222222"))
    assertFalse(store.verify("111111+222222"))
    assertEquals(mapOf("activation" to "yes", "setup" to "done"), commands.status())
  }

  @Test
  fun activateRefusesOtherFormats() {
    val store = activationStore()
    val commands = ActivationCommands(store) { false }
    assertEquals(ActivationCommands.ERROR_FORMAT, commands.activate(null))
    assertEquals(ActivationCommands.ERROR_FORMAT, commands.activate(""))
    assertEquals(ActivationCommands.ERROR_FORMAT, commands.activate("4829+3051"))
    assertEquals(ActivationCommands.ERROR_FORMAT, commands.activate("082917+305186"))
    assertEquals(ActivationCommands.ERROR_FORMAT, commands.activate("482917^305186"))
    assertFalse(store.hasCode())
  }

  @Test
  fun answersOnlyTheShellAndRoot() {
    assertTrue(ActivationCommands.isShellCaller(2000))
    assertTrue(ActivationCommands.isShellCaller(0))
    assertFalse(ActivationCommands.isShellCaller(1000)) // system
    assertFalse(ActivationCommands.isShellCaller(10123)) // an app
    assertFalse(ActivationCommands.isShellCaller(1002000)) // an app of another user
    assertFalse(ActivationCommands.isShellCaller(-1))
  }
}
