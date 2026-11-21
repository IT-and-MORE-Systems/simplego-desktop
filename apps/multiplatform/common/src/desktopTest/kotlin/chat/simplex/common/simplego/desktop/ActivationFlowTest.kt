package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*

class ActivationFlowTest {
  private fun vector(name: String) = SxactVectors.all.single { it.name == name }
  private val desktop = vector("activation-desktop")

  private class FakeEnv(private val keys: List<TrustedActivationKey>) : ActivationFlowEnv {
    lateinit var flow: ActivationFlow
    var preinstalled: ByteArray? = null
    val written = mutableListOf<AppliedConfiguration>()
    var profile: String? = null
    var applies = true
    var starts = 0
    val delays = mutableListOf<Long>()
    val coolingDuringDelay = mutableListOf<Boolean>()
    val logs = mutableListOf<String>()
    var clock = 0L

    override fun trustedKeys() = keys
    override fun readPreinstalled() = preinstalled?.copyOf()
    override fun writeRecord(record: ActivationRecord) {
      written += record.configuration
    }
    override fun hasProfile() = profile != null
    override suspend fun createProfileAndStartChat(name: String): Boolean {
      profile = name
      return startChat()
    }
    override suspend fun startChat(): Boolean {
      starts++
      flow.onApplyResult(applies)
      return applies
    }
    override fun profileName() = profile ?: ""
    override fun log(message: String) {
      logs += message
    }
    override fun now() = clock
    override suspend fun delay(millis: Long) {
      delays += millis
      coolingDuringDelay += flow.coolingDown && !flow.canActivate()
      clock += millis
    }
    override val work: CoroutineDispatcher = Dispatchers.Unconfined
  }

  private fun CoroutineScope.flow(activated: Boolean, env: FakeEnv = FakeEnv(desktop.trustedKeys)): Pair<ActivationFlow, FakeEnv> {
    val f = ActivationFlow(env, this, activated)
    env.flow = f
    return f to env
  }

  private suspend fun ActivationFlow.atCode(bytes: ByteArray = desktop.bytes) {
    assertNotNull(chooseFile("simplego-aktivierung.sxact", bytes)).join()
    assertEquals(ActivationStep.CODE, step)
  }

  @Test
  fun theGate() = runBlocking {
    val (none, _) = flow(activated = false)
    assertEquals(ActivationStep.FILE, none.step)
    assertTrue(none.isShown(hasProfile = false))
    assertTrue(none.isShown(hasProfile = true), "a profile without a record is not activated")

    val (noProfile, _) = flow(activated = true)
    assertEquals(ActivationStep.NAME, noProfile.step, "with the record, a restart continues at the name")
    assertTrue(noProfile.isShown(hasProfile = false))

    val (activated, _) = flow(activated = true)
    assertFalse(activated.isShown(hasProfile = true), "activated with a profile: the chat list")
    assertNull(activated.start(), "nothing is read once activated")
  }

  @Test
  fun thePreinstalledFileIsCheckedAtOnce() = runBlocking {
    val (f, env) = flow(activated = false)
    env.preinstalled = desktop.bytes
    assertNotNull(f.start()).join()
    assertEquals(ActivationStep.CODE, f.step)
    assertTrue(f.file!!.preinstalled)
    assertEquals(listOf(ActivationFlow.MIN_CHECKING_MS), env.delays, "the check is shown at least 700 ms")
  }

  @Test
  fun aMissingPreinstalledFileIsStepOne() = runBlocking {
    val (f, env) = flow(activated = false)
    env.preinstalled = null
    assertNull(f.start())
    assertEquals(ActivationStep.FILE, f.step)
  }

  @Test
  fun aMissingOrUnreadablePreinstalledFileIsNotRead() {
    val dir = Files.createTempDirectory("preinstalled").toFile()
    try {
      assertNull(DesktopFirstStart.readActivationFile(File(dir, "messenger.sxact")), "missing")
      assertNull(DesktopFirstStart.readActivationFile(dir), "a folder")
      val file = File(dir, "messenger.sxact").also { it.writeBytes(desktop.bytes) }
      assertContentEquals(desktop.bytes, DesktopFirstStart.readActivationFile(file))
      if ("posix" in FileSystems.getDefault().supportedFileAttributeViews() && System.getProperty("user.name") != "root") {
        Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("-w-------"))
        assertNull(DesktopFirstStart.readActivationFile(file), "unreadable")
      }
      val large = File(dir, "large.sxact").also { it.writeBytes(ByteArray(200_000)) }
      assertEquals(ActivationFlow.MAX_READ_BYTES, DesktopFirstStart.readActivationFile(large)!!.size, "never more than one byte over the limit")
    } finally {
      dir.walkBottomUp().forEach { it.delete() }
    }
  }

  @Test
  fun aRefusedPreinstalledFileIsStepOneC() = runBlocking {
    val (f, env) = flow(activated = false)
    env.preinstalled = vector("refused-altered-signature").bytes
    assertNotNull(f.start()).join()
    assertEquals(ActivationStep.REFUSED, f.step)
    assertNull(f.file)
    assertEquals(listOf("Activation: file refused, bad_signature"), env.logs, "only the reason name is logged")
    assertTrue(f.canChooseFile(), "another file can be chosen from here")
    f.chooseFile("other.sxact", desktop.bytes)!!.join()
    assertEquals(ActivationStep.CODE, f.step)
  }

  @Test
  fun everyRefusalBeforeTheCodeIsStepOneC() = runBlocking {
    for (name in listOf("refused-unknown-key", "refused-truncated", "refused-too-large", "refused-bad-magic", "update-desktop")) {
      val (f, env) = flow(activated = false)
      f.chooseFile("$name.sxact", vector(name).bytes)!!.join()
      assertEquals(ActivationStep.REFUSED, f.step, name)
      assertEquals(1, env.logs.size, name)
      assertEquals(1, f.shakes, name)
    }
    val (f, env) = flow(activated = false)
    f.chooseFile("update.sxact", vector("update-desktop").bytes)!!.join()
    assertEquals(listOf("Activation: file refused, not_an_activation_file"), env.logs, "an update file is refused here")
  }

  @Test
  fun aWrongCodeWaitsTwoSecondsEveryTimeAndNothingCounts() = runBlocking {
    val (f, env) = flow(activated = false)
    f.atCode()
    env.delays.clear()
    env.coolingDuringDelay.clear()
    repeat(3) { i ->
      f.onCodeChange("929072+630216")
      assertTrue(f.canActivate())
      assertNotNull(f.activate()).join()
      assertTrue(f.wrongCode)
      assertEquals(i + 1, f.shakes)
      assertFalse(f.coolingDown, "the button is back after the delay")
      assertEquals(ActivationStep.CODE, f.step)
    }
    assertEquals(List(3) { ActivationFlow.WRONG_CODE_DELAY_MS }, env.delays, "always 2 s, never growing")
    assertEquals(listOf(true, true, true), env.coolingDuringDelay, "the button waits during the delay")
    assertTrue(env.written.isEmpty(), "nothing is stored")
    assertTrue(env.logs.isEmpty(), "a wrong code is not logged")
    f.onCodeChange("929072+63021")
    assertFalse(f.wrongCode, "typing again brings the hint back")
  }

  @Test
  fun anIncompleteCodeCannotBeTried() = runBlocking {
    val (f, _) = flow(activated = false)
    f.atCode()
    f.onCodeChange("929072+63021")
    assertEquals("929072 + 63021", f.code)
    assertFalse(f.canActivate())
    assertNull(f.activate())
  }

  @Test
  fun theActivationWritesTheRecordAndClearsTheCode() = runBlocking {
    val (f, env) = flow(activated = false)
    f.atCode()
    f.onCodeChange("929072+630215")
    assertEquals("929072 + 630215", f.code)
    f.activate()!!.join()
    assertEquals(ActivationStep.ACTIVATED, f.step)
    assertEquals("", f.code)
    assertTrue(f.activated)
    assertEquals(1, env.written.size)
    assertEquals(NetworkMode.TOR_REQUIRED, f.summary!!.networkMode)
    assertEquals(2, f.summary!!.serverCount, "one SMP and one XFTP server")
    assertTrue(f.isShown(hasProfile = true), "the flow stays until Go to chats")
  }

  @Test
  fun aPhoneFileIsRefusedAfterTheCode() = runBlocking {
    val phone = vector("activation-phone")
    val (f, env) = flow(activated = false)
    f.atCode(phone.bytes)
    f.onCodeChange(phone.code!!)
    f.activate()!!.join()
    assertEquals(ActivationStep.REFUSED, f.step)
    assertEquals(listOf("Activation: file refused, device_class_mismatch"), env.logs)
    assertTrue(env.written.isEmpty())
  }

  @Test
  fun nameThenReadyThenTheChats() = runBlocking {
    val (f, env) = flow(activated = false)
    f.atCode()
    f.onCodeChange("929072+630215")
    f.activate()!!.join()
    assertNull(f.continueAfterActivated())
    assertEquals(ActivationStep.NAME, f.step)
    assertFalse(f.canStart())
    f.onNameChange("x".repeat(50))
    assertEquals(ActivationFlow.MAX_NAME_LENGTH, f.name.length)
    f.onNameChange("  Ada ")
    f.startSimpleGo()!!.join()
    assertEquals("Ada", env.profile)
    assertEquals(ActivationStep.READY, f.step)
    assertEquals("Ada", f.readyName)
    f.goToChats()
    assertFalse(f.isShown(hasProfile = true))
  }

  @Test
  fun anExistingProfileSkipsTheName() = runBlocking {
    val (f, env) = flow(activated = false)
    env.profile = "Old"
    f.atCode()
    f.onCodeChange("929072+630215")
    f.activate()!!.join()
    f.continueAfterActivated()!!.join()
    assertEquals(1, env.starts)
    assertEquals(ActivationStep.READY, f.step)
    assertEquals("Old", f.readyName)
  }

  @Test
  fun aFailedApplyStaysUntilARetrySucceeds() = runBlocking {
    val (f, env) = flow(activated = true)
    env.applies = false
    f.onNameChange("Ada")
    f.startSimpleGo()!!.join()
    assertEquals(ActivationStep.APPLY_FAILED, f.step)
    assertTrue(f.isShown(hasProfile = true))
    f.retryApply()!!.join()
    assertEquals(ActivationStep.APPLY_FAILED, f.step)
    env.applies = true
    f.retryApply()!!.join()
    assertEquals(ActivationStep.READY, f.step)
    assertEquals(3, env.starts)
  }

  @Test
  fun aFailedApplyAtALaterStartHidesTheChatsUntilARetrySucceeds() = runBlocking {
    val (f, env) = flow(activated = true)
    env.profile = "Ada"
    assertFalse(f.isShown(hasProfile = true))
    f.onApplyResult(false)
    assertEquals(ActivationStep.APPLY_FAILED, f.step)
    assertTrue(f.isShown(hasProfile = true))
    f.retryApply()!!.join()
    assertFalse(f.isShown(hasProfile = true))
  }
}
