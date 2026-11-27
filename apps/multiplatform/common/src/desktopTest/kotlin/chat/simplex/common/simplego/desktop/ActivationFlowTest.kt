package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.*
import chat.simplex.res.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*

class ActivationFlowTest {
  private fun vector(name: String) = SxactVectors.all.single { it.name == name }
  private val desktop = vector("activation-desktop")

  private class FakeEnv(private val keys: List<TrustedActivationKey>, override val work: CoroutineDispatcher = Dispatchers.Unconfined) : ActivationFlowEnv {
    lateinit var flow: ActivationFlow
    var preinstalled: ByteArray? = null
    val written = mutableListOf<AppliedConfiguration>()
    val activatedAt = mutableListOf<Long?>()
    var profile: String? = null
    var applies = true
    var starts = 0
    val delays = mutableListOf<Long>()
    val coolingDuringDelay = mutableListOf<Boolean>()
    val logs = mutableListOf<String>()
    var clock = 1_763_712_000_123L
    /** The codes written by the setup's protection mode. */
    val codes = mutableListOf<String>()

    override fun trustedKeys() = keys
    override fun readPreinstalled() = preinstalled?.copyOf()
    override fun writeRecord(record: ActivationRecord) {
      written += record.configuration
      activatedAt += record.activatedAt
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
    override fun protectionOn() = codes.isNotEmpty()
    override suspend fun setCode(code: String): Boolean {
      codes += code
      return true
    }
    override suspend fun delay(millis: Long) {
      delays += millis
      coolingDuringDelay += flow.coolingDown && !flow.canActivate()
      clock += millis
    }
  }

  private fun CoroutineScope.flow(activated: Boolean, env: FakeEnv = FakeEnv(desktop.trustedKeys)): Pair<ActivationFlow, FakeEnv> {
    val f = ActivationFlow(env, this, activated)
    env.flow = f
    return f to env
  }

  private suspend fun ActivationFlow.atCode(bytes: ByteArray = desktop.bytes) {
    if (step == ActivationStep.WELCOME) assertNull(begin())
    assertNotNull(chooseFile("simplego-aktivierung.sxact", bytes)).join()
    assertEquals(ActivationStep.CODE, step)
  }

  @Test
  fun theGate() = runBlocking {
    val (none, _) = flow(activated = false)
    assertEquals(ActivationStep.WELCOME, none.step, "the activation starts with the welcome")
    assertTrue(none.isShown(hasProfile = false))
    assertTrue(none.isShown(hasProfile = true), "a profile without a record is not activated")

    val (noProfile, _) = flow(activated = true)
    assertEquals(ActivationStep.NAME, noProfile.step, "with the record, a restart continues at the name")
    assertTrue(noProfile.isShown(hasProfile = false))

    val (activated, _) = flow(activated = true)
    assertFalse(activated.isShown(hasProfile = true), "activated with a profile: the chat list")
    assertNull(activated.begin(), "nothing is read once activated")
  }

  @Test
  fun theWelcomeThenThePreinstalledFileIsChecked() = runBlocking {
    val (f, env) = flow(activated = false, env = FakeEnv(desktop.trustedKeys, Dispatchers.Default))
    env.preinstalled = desktop.bytes
    assertEquals(ActivationStep.WELCOME, f.step, "the preinstalled file waits for the welcome")
    assertEquals(ActivationPlate(PlateLabel.LETS_START, true, true), f.plate())
    assertTrue(env.delays.isEmpty())
    val job = assertNotNull(f.begin())
    // what step 1 shows while the check runs
    assertEquals(ActivationStep.CHECKING, f.step)
    assertEquals(1, f.step.scene)
    assertTrue(f.ringDrawing())
    assertTrue(f.dropAreaPreinstalled(), "the drop area says Placed on this laptop")
    assertEquals(ActivationPlate(PlateLabel.CHECKING, false, false), f.plate())
    job.join()
    assertEquals(ActivationStep.CODE, f.step)
    assertTrue(f.file!!.preinstalled)
    assertTrue(f.fileCardPreinstalled(), "step 2 names it Placed on this laptop")
    assertEquals(listOf(ActivationFlow.PREINSTALLED_CHECKING_MS), env.delays, "the preinstalled file's check is shown 2600 ms, as in the design")
  }

  @Test
  fun aChosenFileIsCheckedAsLongAsTheDesignShowsIt() = runBlocking {
    val (f, env) = flow(activated = false)
    f.begin()
    f.chooseFile("simplego-aktivierung.sxact", desktop.bytes)!!.join()
    assertEquals(ActivationStep.CODE, f.step)
    assertEquals(listOf(ActivationFlow.CHECKING_MS), env.delays, "1100 ms, as in the design, and at least 700 ms")
    assertTrue(ActivationFlow.CHECKING_MS >= 700 && ActivationFlow.PREINSTALLED_CHECKING_MS >= 700)
  }

  @Test
  fun aMissingPreinstalledFileIsStepOne() = runBlocking {
    val (f, env) = flow(activated = false)
    env.preinstalled = null
    assertNull(f.begin())
    assertEquals(ActivationStep.FILE, f.step)
    assertEquals(ActivationPlate(PlateLabel.CHOOSE_FILE, true, true), f.plate())
    assertFalse(f.dropAreaPreinstalled())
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
    assertNotNull(f.begin()).join()
    assertEquals(ActivationStep.REFUSED, f.step)
    assertNull(f.file)
    assertEquals(listOf("Activation: file refused, bad_signature"), env.logs, "only the reason name is logged")
    assertTrue(f.canChooseFile(), "another file can be chosen from here")
    assertEquals(ActivationPlate(PlateLabel.CHOOSE_OTHER_FILE, true, true), f.plate())
    f.chooseFile("other.sxact", desktop.bytes)!!.join()
    assertEquals(ActivationStep.CODE, f.step)
  }

  @Test
  fun everyRefusalBeforeTheCodeIsStepOneC() = runBlocking {
    for (name in listOf("refused-unknown-key", "refused-truncated", "refused-too-large", "refused-bad-magic", "update-desktop")) {
      val (f, env) = flow(activated = false)
      f.begin()
      f.chooseFile("$name.sxact", vector(name).bytes)!!.join()
      assertEquals(ActivationStep.REFUSED, f.step, name)
      assertEquals(1, env.logs.size, name)
      assertEquals(1, f.shakes, name)
    }
    val (f, env) = flow(activated = false)
    f.begin()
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
      assertEquals(CodeFieldState.WRONG, f.codeFieldState())
      assertEquals(i + 1, f.shakes)
      assertFalse(f.coolingDown, "the button is back after the delay")
      assertEquals(ActivationStep.CODE, f.step)
    }
    assertEquals(List(3) { ActivationFlow.WRONG_CODE_DELAY_MS }, env.delays, "always 2 s, never growing")
    assertEquals(listOf(true, true, true), env.coolingDuringDelay, "the button waits during the delay")
    assertEquals(ActivationPlate(PlateLabel.ACTIVATE, true, true), f.plate(), "Activate again after the delay")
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
    assertEquals(CodeFieldState.EMPTY, f.codeFieldState())
    assertEquals(ActivationPlate(PlateLabel.ACTIVATE, false, true), f.plate(), "disabled until the code is complete")
    f.onCodeChange("929072+630215")
    assertEquals(CodeFieldState.COMPLETE, f.codeFieldState())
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
    assertEquals(listOf<Long?>(env.clock / 1000), env.activatedAt, "the record keeps when it was activated, UTC seconds")
    assertEquals(ActivatedRow(NetworkMode.TOR_REQUIRED, locked = true), f.activatedRow())
    assertFalse(f.backVisible(), "no way back after the activation")
  }

  @Test
  fun aPhoneFileShowsTheOtherDeviceCardAfterTheCode() = runBlocking {
    val phone = vector("activation-phone")
    val (f, env) = flow(activated = false)
    f.atCode(phone.bytes)
    f.onCodeChange(phone.code!!)
    f.activate()!!.join()
    assertEquals(ActivationStep.CODE, f.step)
    assertTrue(f.otherDevice)
    assertEquals("", f.code, "the code is cleared")
    assertEquals(1, f.shakes, "one shake")
    assertEquals(listOf("Activation: file refused, device_class_mismatch"), env.logs)
    assertTrue(env.written.isEmpty(), "nothing is written")
    assertEquals(ActivationPlate(PlateLabel.CHOOSE_OTHER_FILE, true, true), f.plate())
    f.onCodeChange("1")
    assertEquals("", f.code, "no code can be typed on the card")
    f.pressPlate(chooseFile = { fail("the plate goes back to step 1, it does not open the chooser") })
    assertEquals(ActivationStep.FILE, f.step)
    assertNull(f.file)
    assertFalse(f.otherDevice)
  }

  @Test
  fun theBackChevronOnStepsOneAndTwo() = runBlocking {
    val (f, _) = flow(activated = false)
    assertFalse(f.backVisible(), "not on the welcome")
    f.begin()
    assertTrue(f.backVisible())
    f.back()
    assertEquals(ActivationStep.WELCOME, f.step)
    f.atCode()
    f.onCodeChange("929072+63")
    assertTrue(f.backVisible())
    f.back()
    assertEquals(ActivationStep.FILE, f.step)
    assertNull(f.file, "the file is forgotten")
    assertEquals("", f.code)
  }

  @Test
  fun thePlatesOfTheSteps() = runBlocking {
    val (f, env) = flow(activated = false)
    assertEquals(PlateLabel.LETS_START, f.plate().label)
    var chooserOpened = 0
    f.pressPlate { chooserOpened++ }
    assertEquals(ActivationStep.FILE, f.step)
    f.pressPlate { chooserOpened++ }
    assertEquals(1, chooserOpened, "step 1's plate opens the file chooser")
    f.atCode()
    f.onCodeChange("929072+630215")
    f.activate()!!.join()
    assertEquals(ActivationPlate(PlateLabel.CONTINUE, true, true), f.plate())
    f.pressPlate {}
    assertEquals(ActivationStep.NAME, f.step)
    assertEquals(ActivationPlate(PlateLabel.CONTINUE, false, true), f.plate(), "disabled until a name is typed")
    assertEquals("?", f.initial())
    f.onNameChange(" ada")
    assertEquals("A", f.initial())
    assertEquals(ActivationPlate(PlateLabel.CONTINUE, true, true), f.plate())
    f.pressPlate {}
    assertEquals(ActivationStep.PROTECTION, f.step, "after the name: protection mode")
    assertNull(env.profile, "the profile waits for the choice")
    assertFalse(f.plateShown(), "the page carries its own button")
    f.pressPlate {}
    // the start runs in the flow's scope
    while (f.step != ActivationStep.READY) yield()
    assertTrue(f.readyViaTor())
    assertEquals("ada", env.profile)
  }

  @Test
  fun nameThenProtectionThenReadyThenTheChats() = runBlocking {
    val (f, env) = flow(activated = false)
    f.atCode()
    f.onCodeChange("929072+630215")
    f.activate()!!.join()
    f.continueAfterActivated()
    assertEquals(ActivationStep.NAME, f.step)
    assertFalse(f.canStart())
    f.onNameChange("x".repeat(50))
    assertEquals(ActivationFlow.MAX_NAME_LENGTH, f.name.length)
    f.onNameChange("  Ada ")
    f.continueAfterName()
    assertEquals(ActivationStep.PROTECTION, f.step)
    assertEquals(5, f.step.scene)
    f.continueProtection()!!.join()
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
    f.continueAfterActivated()
    assertEquals(ActivationStep.PROTECTION, f.step)
    assertEquals(0, env.starts, "the chat starts after the choice")
    f.backFromProtection()
    assertEquals(ActivationStep.ACTIVATED, f.step, "back to the activated step: there is no name to change")
    f.continueAfterActivated()
    f.continueProtection()!!.join()
    assertEquals(1, env.starts)
    assertEquals(ActivationStep.READY, f.step)
    assertEquals("Old", f.readyName)
  }

  /** The name, then off on the page "Protection mode": the start of SimpleGo. */
  private suspend fun ActivationFlow.startWithProtectionOff(name: String = "Ada") {
    onNameChange(name)
    continueAfterName()
    assertEquals(ActivationStep.PROTECTION, step)
    continueProtection()?.join()
  }

  @Test
  fun aFailedApplyStaysUntilARetrySucceeds() = runBlocking {
    val (f, env) = flow(activated = true)
    env.applies = false
    f.startWithProtectionOff()
    assertEquals(ActivationStep.APPLY_FAILED, f.step)
    assertEquals(8, f.step.scene, "its own scene")
    assertEquals(ActivationPlate(PlateLabel.TRY_AGAIN, true, true), f.plate())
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

  private fun CodeEntry.type(code: String) {
    for (c in code) press(c.toString())
    press("=")
  }

  @Test
  fun protectionModeIsOffByDefaultAndOffGoesToTheLastPage() = runBlocking {
    val (f, env) = flow(activated = true)
    f.onNameChange("Ada")
    f.continueAfterName()
    assertEquals(ActivationStep.PROTECTION, f.step)
    assertFalse(f.protection, "Off is preselected")
    assertEquals(0, f.progress(), "optional: no counter")
    assertTrue(f.topBackVisible())
    assertFalse(f.backVisible())
    // back to the name, which is kept
    f.topBack()
    assertEquals(ActivationStep.NAME, f.step)
    assertEquals("Ada", f.name)
    f.continueAfterName()
    f.selectProtection(true)
    assertTrue(f.protection)
    f.selectProtection(false)
    f.continueProtection()!!.join()
    assertEquals(ActivationStep.READY, f.step)
    assertFalse(f.codeSet)
    assertTrue(env.codes.isEmpty(), "no code with protection mode off")
  }

  @Test
  fun protectionModeOnSetsTheCodeThenTheLastPage() = runBlocking {
    val (f, env) = flow(activated = true)
    f.onNameChange("Ada")
    f.continueAfterName()
    f.selectProtection(true)
    assertNull(f.continueProtection())
    assertEquals(ActivationStep.CALC_CODE, f.step, "the code pages")
    assertFalse(f.plateShown(), "= of the keypad ends each step")
    assertNull(env.profile, "SimpleGo starts after the code")
    val entry = f.codeEntry!!
    assertEquals(listOf(CodeStep.NEW, CodeStep.CONFIRM), entry.steps)
    // step 1: the new code as typed, with its strength
    assertEquals("", entry.display(), "empty: only the cursor")
    for (c in "123456+654321") entry.press(c.toString())
    assertEquals("123456+654321", entry.display())
    assertTrue(entry.meterShown())
    assertEquals(chat.simplex.common.simplego.unlock.CalculatorCode.Strength.STRONG, entry.strength())
    entry.press("=")
    while (entry.step != CodeStep.CONFIRM) yield()
    // step 2 starts empty and shows nothing of what is typed
    assertEquals("", entry.display())
    for (c in "123456+654321") {
      entry.press(c.toString())
      assertEquals("", entry.display(), "nothing shown while step 2 is typed")
    }
    assertFalse(entry.meterShown())
    entry.press("=")
    while (f.step != ActivationStep.READY) yield()
    assertEquals(listOf("123456+654321"), env.codes)
    assertTrue(f.codeSet)
    assertEquals("Ada", env.profile)
    assertEquals(0, f.progress(), "the last page shows no counter")
  }

  @Test
  fun theCodePagesGoBackStepByStepAndWarnOfAShortCode() = runBlocking {
    val (f, env) = flow(activated = true)
    f.onNameChange("Ada")
    f.continueAfterName()
    f.selectProtection(true)
    f.continueProtection()
    val entry = f.codeEntry!!
    // not a code by the shared rules
    entry.type("4+73")
    assertEquals(CodeMessage.INVALID, entry.message)
    entry.press("C")
    // a short code: the sheet, a longer one, or this one anyway
    entry.type("48+73")
    assertTrue(entry.weak)
    entry.chooseLonger()
    assertFalse(entry.weak)
    assertEquals("", entry.display())
    entry.type("48+73")
    entry.useAnyway()!!.join()
    assertEquals(CodeStep.CONFIRM, entry.step)
    entry.type("48+74")
    assertEquals(CodeMessage.MISMATCH, entry.message)
    // back: step 2 to step 1, empty again; then step 1 to the choice; nothing is set
    for (c in "48+7") entry.press(c.toString())
    f.codeBack()
    assertEquals(ActivationStep.CALC_CODE, f.step)
    assertEquals(CodeStep.NEW, entry.step)
    assertEquals("", entry.display())
    assertEquals(CodeMessage.NONE, entry.message)
    f.codeBack()
    assertEquals(ActivationStep.PROTECTION, f.step)
    assertTrue(f.protection, "the choice is kept")
    assertTrue(env.codes.isEmpty())
    assertNull(env.profile)
  }

  @Test
  fun theLastPageListsProtectionModeOnlyWhenItWasTurnedOn() = runBlocking {
    val (off, _) = flow(activated = true)
    off.startWithProtectionOff()
    assertEquals(ActivationStep.READY, off.step)
    assertFalse(off.plateShown(), "Open SimpleGo is in the page")
    assertEquals(ActivationPlate(PlateLabel.OPEN_SIMPLEGO, true, true), off.plate())
    val rows = doneRows(off.readyViaTor(), off.supportConnected, off.codeSet)
    assertEquals(listOf(MRdesktopMain.strings.sg_act_g1, MRdesktopMain.strings.sg_act_gTor, MRdesktopMain.strings.sg_done_support), rows.map { it.title })
    assertTrue(rows[2].pending, "the support contact is pending until it is confirmed")
    // protection mode on, direct connections, the support confirmed
    val on = doneRows(viaTor = false, supportConnected = true, protectionOn = true)
    assertEquals(listOf(MRdesktopMain.strings.sg_act_g1, MRdesktopMain.strings.sg_act_gDir, MRdesktopMain.strings.sg_done_support, MRdesktopMain.strings.sg_done_pm), on.map { it.title })
    assertFalse(on[2].pending)
    // Open SimpleGo: the chats
    off.pressPlate {}
    assertFalse(off.isShown(hasProfile = true))
  }

  @Test
  fun aCodeSetBeforeKeepsProtectionModeOn() = runBlocking {
    // the setup stopped after the code was written, before the profile
    val (f, env) = flow(activated = true)
    env.codes += "123456+654321"
    f.onNameChange("Ada")
    f.continueAfterName()
    assertTrue(f.protection)
    assertTrue(f.codeSet)
    f.selectProtection(false)
    assertTrue(f.protection, "off would need the code: not offered")
    f.continueProtection()!!.join()
    assertEquals(ActivationStep.READY, f.step, "no second code")
    assertEquals(1, env.codes.size)
  }

  @Test
  fun aChatThatDoesNotStartLeavesTheChoice() = runBlocking {
    val env = FakeEnv(desktop.trustedKeys)
    val noStart = object : ActivationFlowEnv by env {
      override suspend fun createProfileAndStartChat(name: String) = false
    }
    val f = ActivationFlow(noStart, this, activated = true)
    env.flow = f
    f.startWithProtectionOff()
    assertEquals(ActivationStep.PROTECTION, f.step)
    assertFalse(f.busy)
  }

  @Test
  fun theWelcomeAndTheCounterAgree() = runBlocking {
    // the three things of the welcome are the three counted steps: the file, the code from the card, the name
    assertEquals(3, ActivationFlow.STEPS)
    for ((locale, steps, of) in listOf(Triple(java.util.Locale.ENGLISH, "Ready in three steps", "Step 3 of 3"), Triple(java.util.Locale.GERMAN, "In drei Schritten bereit", "Schritt 3 von 3"))) {
      assertEquals(steps, MRdesktopMain.strings.sg_act_w0.localized(locale))
      assertEquals(of, String.format(MRdesktopMain.strings.sg_act_st.localized(locale), ActivationFlow.STEPS))
    }
  }

  @Test
  fun theProgressAndTheBackButtonPerStep() = runBlocking {
    val (f, env) = flow(activated = false)
    fun check(step: ActivationStep, progress: Int, back: Boolean) {
      assertEquals(step, f.step)
      assertEquals(progress, f.progress(), "progress on $step")
      assertEquals(back, f.backVisible(), "back on $step")
    }
    check(ActivationStep.WELCOME, 0, false)
    f.begin()
    check(ActivationStep.FILE, 1, true)
    val checking = f.chooseFile("simplego-aktivierung.sxact", desktop.bytes)!!
    check(ActivationStep.CHECKING, 1, true)
    checking.join()
    check(ActivationStep.CODE, 2, true)
    f.onCodeChange(desktop.code!!)
    f.activate()!!.join()
    check(ActivationStep.ACTIVATED, 2, false)
    f.continueAfterActivated()
    check(ActivationStep.NAME, 3, false)
    f.onNameChange("Ada")
    f.continueAfterName()
    check(ActivationStep.PROTECTION, 0, false)
    f.continueProtection()!!.join()
    check(ActivationStep.READY, 0, false)

    val (r, _) = flow(activated = false)
    r.begin()
    r.chooseFile("forged.sxact", ByteArray(10))!!.join()
    assertEquals(ActivationStep.REFUSED, r.step)
    assertEquals(1, r.progress())
    assertTrue(r.backVisible())

    val (a, ae) = flow(activated = true)
    ae.applies = false
    a.startWithProtectionOff()
    assertEquals(ActivationStep.APPLY_FAILED, a.step)
    assertEquals(3, a.progress())
    assertFalse(a.backVisible())
    assertTrue(env.written.isNotEmpty())
  }
}
