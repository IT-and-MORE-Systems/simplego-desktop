package chat.simplex.common.simplego.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import chat.simplex.common.simplego.activation.*
import kotlinx.coroutines.*

/**
 * The steps of the activation at first start. [scene] is the scene of the design file
 * (`activation-desktop-v2.dc.html`) the step is drawn on: the file's checking and refused states
 * are states of scene 1, and the failed apply has a scene of its own built like the refused file.
 */
enum class ActivationStep(val scene: Int) {
  WELCOME(0), FILE(1), CHECKING(1), REFUSED(1), CODE(2), ACTIVATED(3), NAME(4), CALC_CODE(5), READY(6), APPLY_FAILED(7)
}

/** What step 3 shows: the network mode and the number of own servers (SMP plus XFTP). */
class ActivationSummary(val networkMode: NetworkMode, val serverCount: Int) {
  companion object {
    fun of(c: AppliedConfiguration) = ActivationSummary(c.networkMode, c.smpServers.size + c.xftpServers.size)
  }
}

/** The file being activated: only its name and whether it is the preinstalled one are shown. */
class ChosenActivationFile(val name: String, bytes: ByteArray, val preinstalled: Boolean) {
  private val content = bytes.copyOf()
  fun bytes(): ByteArray = content
  fun wipe() = content.fill(0)
  override fun toString(): String = "ChosenActivationFile(${if (preinstalled) "preinstalled" else "chosen"})"
}

/** The labels of the continue plate (`p0` to `p5`, `pc`, `px`, `pw` of the design file, and the retry). */
enum class PlateLabel { LETS_START, CHOOSE_FILE, CHECKING, CHOOSE_OTHER_FILE, ACTIVATE, ONE_MOMENT, CONTINUE, START_SIMPLEGO, OPEN_CALCULATOR, GO_TO_CHATS, TRY_AGAIN }

/** The continue plate of a step: its label, whether it can be pressed and whether it shows the arrow. */
data class ActivationPlate(val label: PlateLabel, val enabled: Boolean, val arrow: Boolean)

/** The border of the code field: `#3A321C`, gold for a complete code, `#FB923C` after a wrong code. */
enum class CodeFieldState { EMPTY, COMPLETE, WRONG }

/** What the network row of step 3 says, and whether it shows the lock. */
data class ActivatedRow(val mode: NetworkMode, val locked: Boolean)

/** What the flow needs from the app; the tests use a fake. */
interface ActivationFlowEnv {
  fun trustedKeys(): List<TrustedActivationKey>
  /** The preinstalled activation file, or null when it does not exist or cannot be read. */
  fun readPreinstalled(): ByteArray?
  fun writeRecord(record: ActivationRecord)
  fun hasProfile(): Boolean
  /** Creates the profile with [name] and starts the chat; true when the chat runs afterwards. */
  suspend fun createProfileAndStartChat(name: String): Boolean
  /** Starts the chat for the existing profile; true when the chat runs afterwards. */
  suspend fun startChat(): Boolean
  /** The name of the existing profile, for the last step. */
  fun profileName(): String
  /** Logs one line; never a code, a key, an address or file content. */
  fun log(message: String)
  /** Milliseconds since the epoch (UTC). */
  fun now(): Long
  suspend fun delay(millis: Long)
  /** Where the signature check and the key derivation run, off the UI thread. */
  val work: CoroutineDispatcher
  /** Whether step 5 sets the calculator code: the disguise is on and has no code yet (Briefing Desktop 17). */
  fun codeStepWanted(): Boolean = false
  /** Writes the first calculator code (a valid normalized code); true when it was written. */
  suspend fun setCode(code: String): Boolean = false
  /** The code step of an existing install is done. */
  fun codeStepDone() {}
}

/**
 * SimpleGo: the activation at first start (Briefing Desktop 08, sections 2 and 3, and Desktop 09,
 * section 4). It decides what is shown and does the work behind each step; [ActivationFlowView]
 * only draws it.
 *
 * - No record: the welcome (step 0). Its plate goes to step 1, or with the preinstalled file
 *   straight to its check. A refused file, for any reason, is step 1's refused state; the reason is
 *   only logged by name. An update file is refused here too.
 * - Step 2: the code in its display form ([ActivationCodeInput]); the import runs off the UI
 *   thread. A wrong code shows its hint, and the plate waits [WRONG_CODE_DELAY_MS]; nothing counts
 *   or stores wrong codes. A file for another device class after a correct code shows the
 *   other-device card; nothing is written. A successful import writes the record with its
 *   activation time, clears the code and shows step 3.
 * - With the record, a missing profile is step 4, also after a restart; an existing profile skips
 *   it. The chat is started for the profile, which applies the activation (start hook); a failed
 *   apply is its own scene until a retry succeeds.
 */
class ActivationFlow(
  private val env: ActivationFlowEnv,
  private val scope: CoroutineScope,
  activated: Boolean,
  /** An activated install of an earlier build: only step 5, the calculator code, as its own scene. */
  val codeOnly: Boolean = false,
) {
  var activated by mutableStateOf(activated || codeOnly)
    private set
  var step by mutableStateOf(if (codeOnly) ActivationStep.CALC_CODE else if (activated) ActivationStep.NAME else ActivationStep.WELCOME)
    private set
  /** The calculator of step 5 and whether it is open. */
  var codeEntry by mutableStateOf<CodeEntry?>(null)
    private set
  var codeOpen by mutableStateOf(false)
    private set
  /** The code was set in step 5: the last step says that SimpleGo starts as a calculator. */
  var codeSet by mutableStateOf(false)
    private set
  /** A check runs (the ring draws itself) or the chat starts; the plate waits. */
  var busy by mutableStateOf(false)
    private set
  var file by mutableStateOf<ChosenActivationFile?>(null)
    private set
  var code by mutableStateOf("")
    private set
  var wrongCode by mutableStateOf(false)
    private set
  var coolingDown by mutableStateOf(false)
    private set
  /** The code was right, but the file is for another device class. */
  var otherDevice by mutableStateOf(false)
    private set
  /** Counts the shakes asked for, so each new one plays again. */
  var shakes by mutableStateOf(0)
    private set
  var name by mutableStateOf("")
    private set
  var summary by mutableStateOf<ActivationSummary?>(null)
    private set
  var readyName by mutableStateOf("")
    private set
  var applyFailed by mutableStateOf(false)
    private set
  /** Between the activation and "Go to chats" the flow stays in front of the chat list. */
  var finishing by mutableStateOf(false)
    private set

  /** Whether the flow is in front of everything else. */
  fun isShown(hasProfile: Boolean): Boolean = !activated || !hasProfile || applyFailed || finishing

  /** The welcome's plate: the preinstalled file, if there is one, is checked at once; else step 1. */
  fun begin(): Job? {
    if (step != ActivationStep.WELCOME || activated) return null
    val bytes = env.readPreinstalled()
    if (bytes == null) {
      step = ActivationStep.FILE
      return null
    }
    return try {
      step = ActivationStep.FILE
      chooseFile(PREINSTALLED_NAME, bytes, preinstalled = true)
    } finally {
      bytes.fill(0)
    }
  }

  fun canChooseFile(): Boolean = !busy && (step == ActivationStep.FILE || step == ActivationStep.REFUSED)

  /**
   * Step 1 while checking, until the signature check answered and at least as long as the design file
   * shows it: [CHECKING_MS] for a chosen file, [PREINSTALLED_CHECKING_MS] for the preinstalled one,
   * which is checked while step 1 is still opening.
   */
  fun chooseFile(name: String, bytes: ByteArray, preinstalled: Boolean = false): Job? {
    if (!canChooseFile() || activated) return null
    file?.wipe()
    val chosen = ChosenActivationFile(name, bytes.copyOf(MAX_READ_BYTES.coerceAtMost(bytes.size)), preinstalled)
    file = chosen
    wrongCode = false
    otherDevice = false
    busy = true
    step = ActivationStep.CHECKING
    val started = env.now()
    return scope.launch {
      val verified = withContext(env.work) { VerifiedActivationFile.read(chosen.bytes(), env.trustedKeys()) }
      val left = (if (preinstalled) PREINSTALLED_CHECKING_MS else CHECKING_MS) - (env.now() - started)
      if (left > 0) env.delay(left)
      busy = false
      when {
        verified is ActivationResult.Success && verified.value.kind == ActivationFileKind.ACTIVATION -> step = ActivationStep.CODE
        verified is ActivationResult.Success -> refuse(RefusalReason.NOT_AN_ACTIVATION_FILE)
        verified is ActivationResult.Refused -> refuse(verified.reason)
      }
    }
  }

  private fun refuse(reason: RefusalReason) {
    env.log("Activation: file refused, ${reason.code}")
    forgetFile()
    step = ActivationStep.REFUSED
    shakes++
  }

  private fun forgetFile() {
    file?.wipe()
    file = null
    code = ""
    wrongCode = false
    otherDevice = false
  }

  /** The back chevron of steps 1 and 2: step 2 to step 1, step 1 to the welcome. Not while a check runs. */
  fun canGoBack(): Boolean = !busy && step in BACK_STEPS

  fun back() {
    if (!canGoBack()) return
    forgetFile()
    step = if (step == ActivationStep.CODE) ActivationStep.FILE else ActivationStep.WELCOME
  }

  fun onCodeChange(raw: String) {
    if (step != ActivationStep.CODE || busy || otherDevice) return
    code = ActivationCodeInput.format(raw)
    wrongCode = false
  }

  fun canActivate(): Boolean = step == ActivationStep.CODE && !busy && !coolingDown && !otherDevice && ActivationCodeInput.isComplete(code)

  fun activate(): Job? {
    if (!canActivate()) return null
    val chosen = file ?: return null
    val typed = code
    busy = true
    wrongCode = false
    return scope.launch {
      val result = withContext(env.work) {
        ActivationImport.importActivation(chosen.bytes(), env.trustedKeys(), typed, DeviceClass.DESKTOP)
      }
      when (result) {
        is ActivationResult.Success -> {
          val payload = result.value
          try {
            val record = ActivationRecord.fromActivation(payload, activatedAt = env.now() / 1000)
            try {
              env.writeRecord(record)
              summary = ActivationSummary.of(record.configuration)
            } finally {
              record.wipe()
            }
          } catch (e: Exception) {
            env.log("Activation: the record could not be written, ${e.javaClass.simpleName}")
            busy = false
            refuse(RefusalReason.BAD_PAYLOAD)
            return@launch
          } finally {
            payload.wipe()
          }
          chosen.wipe()
          file = ChosenActivationFile(chosen.name, ByteArray(0), chosen.preinstalled)
          code = ""
          activated = true
          finishing = true
          busy = false
          step = ActivationStep.ACTIVATED
        }
        is ActivationResult.Refused -> when (result.reason) {
          RefusalReason.WRONG_CODE, RefusalReason.BAD_CODE -> {
            busy = false
            wrongCode = true
            shakes++
            coolingDown = true
            env.delay(WRONG_CODE_DELAY_MS)
            coolingDown = false
          }
          RefusalReason.DEVICE_CLASS_MISMATCH -> {
            env.log("Activation: file refused, ${result.reason.code}")
            busy = false
            code = ""
            otherDevice = true
            shakes++
          }
          else -> {
            busy = false
            refuse(result.reason)
          }
        }
      }
    }
  }

  /** The other-device card's plate: back to step 1 for another file. */
  fun chooseOtherFileAfterCode() {
    if (step != ActivationStep.CODE || !otherDevice) return
    forgetFile()
    step = ActivationStep.FILE
  }

  /** Step 3 to step 4, or with an existing profile straight to the chat start. */
  fun continueAfterActivated(): Job? {
    if (step != ActivationStep.ACTIVATED || busy) return null
    if (!env.hasProfile()) {
      step = ActivationStep.NAME
      return null
    }
    busy = true
    return scope.launch {
      val running = env.startChat()
      busy = false
      if (running && !applyFailed) {
        readyName = env.profileName()
        step = afterStart()
      }
    }
  }

  /** After the chat started: step 5 while the calculator code is still to be set, else the last step. */
  private fun afterStart(): ActivationStep = if (env.codeStepWanted()) ActivationStep.CALC_CODE else ActivationStep.READY

  /** Step 5's plate: the code's calculator opens as a circle from the plate. */
  fun openCodeCalculator() {
    if (step != ActivationStep.CALC_CODE || codeOpen) return
    codeEntry = CodeEntry(
      listOf(CodeStep.NEW, CodeStep.CONFIRM), scope,
      verify = { false },
      finish = { code -> withContext(env.work) { env.setCode(code) } },
      pause = { env.delay(it) },
      onDone = ::codeAccepted,
    )
    codeOpen = true
  }

  /** Back chevron or Esc: the calculator closes into the plate; nothing is set. */
  fun closeCodeCalculator() {
    if (codeEntry?.done == true) return
    codeOpen = false
  }

  private fun codeAccepted() {
    codeOpen = false
    codeSet = true
    scope.launch {
      env.delay(CODE_CLOSE_MS)
      if (codeOnly) env.codeStepDone() else step = ActivationStep.READY
    }
  }

  fun onNameChange(raw: String) {
    if (step != ActivationStep.NAME || busy) return
    name = raw.take(MAX_NAME_LENGTH)
  }

  fun canStart(): Boolean = step == ActivationStep.NAME && !busy && name.isNotBlank()

  fun startSimpleGo(): Job? {
    if (!canStart()) return null
    val profileName = name.trim()
    busy = true
    finishing = true
    return scope.launch {
      val running = env.createProfileAndStartChat(profileName)
      busy = false
      if (running && !applyFailed) {
        readyName = profileName
        step = afterStart()
      }
    }
  }

  /** The start hook's answer after every apply. */
  fun onApplyResult(applied: Boolean) {
    applyFailed = !applied
    if (!applied) step = ActivationStep.APPLY_FAILED
  }

  fun retryApply(): Job? {
    if (step != ActivationStep.APPLY_FAILED || busy) return null
    busy = true
    return scope.launch {
      val running = env.startChat()
      busy = false
      if (running && !applyFailed) {
        if (finishing) {
          readyName = env.profileName()
          step = afterStart()
        } else {
          step = ActivationStep.NAME
        }
      }
    }
  }

  fun goToChats() {
    if (step != ActivationStep.READY) return
    name = ""
    finishing = false
  }

  // What the view draws; every decision is here

  /** The continue plate of the current step (design file: `plateText`, `plateOff`, `showArrow`). */
  fun plate(): ActivationPlate = when (step) {
    ActivationStep.WELCOME -> ActivationPlate(PlateLabel.LETS_START, true, true)
    ActivationStep.FILE -> ActivationPlate(PlateLabel.CHOOSE_FILE, canChooseFile(), true)
    ActivationStep.CHECKING -> ActivationPlate(PlateLabel.CHECKING, false, false)
    ActivationStep.REFUSED -> ActivationPlate(PlateLabel.CHOOSE_OTHER_FILE, canChooseFile(), true)
    ActivationStep.CODE -> when {
      otherDevice -> ActivationPlate(PlateLabel.CHOOSE_OTHER_FILE, true, true)
      busy -> ActivationPlate(PlateLabel.CHECKING, false, false)
      coolingDown -> ActivationPlate(PlateLabel.ONE_MOMENT, false, false)
      else -> ActivationPlate(PlateLabel.ACTIVATE, canActivate(), true)
    }
    ActivationStep.ACTIVATED -> ActivationPlate(PlateLabel.CONTINUE, !busy, true)
    ActivationStep.NAME -> ActivationPlate(PlateLabel.START_SIMPLEGO, canStart(), true)
    ActivationStep.CALC_CODE -> ActivationPlate(PlateLabel.OPEN_CALCULATOR, !codeOpen, true)
    ActivationStep.READY -> ActivationPlate(PlateLabel.GO_TO_CHATS, true, true)
    ActivationStep.APPLY_FAILED -> ActivationPlate(PlateLabel.TRY_AGAIN, !busy, true)
  }

  /** The plate was pressed (or Enter): what it does in the current step. */
  fun pressPlate(chooseFile: () -> Unit) {
    if (!plate().enabled) return
    when (step) {
      ActivationStep.WELCOME -> begin()
      ActivationStep.FILE, ActivationStep.REFUSED -> chooseFile()
      ActivationStep.CHECKING -> {}
      ActivationStep.CODE -> if (otherDevice) chooseOtherFileAfterCode() else activate()
      ActivationStep.ACTIVATED -> continueAfterActivated()
      ActivationStep.NAME -> startSimpleGo()
      ActivationStep.CALC_CODE -> openCodeCalculator()
      ActivationStep.READY -> goToChats()
      ActivationStep.APPLY_FAILED -> retryApply()
    }
  }

  /** The back button is shown on steps 1 and 2 only. */
  fun backVisible(): Boolean = step in BACK_STEPS

  /**
   * The progress of the left half (`PROG` of `activation-desktop-v4.dc.html`): 0 on the welcome,
   * which hides it, then the reached bar of [STEPS]. The activated step still counts as 2. The failed
   * apply, not in the design file, counts as 3: it is the start of SimpleGo after the name. The code
   * step of an existing install hides it too: it is not part of an activation.
   */
  fun progress(): Int = if (codeOnly) 0 else when (step) {
    ActivationStep.WELCOME -> 0
    ActivationStep.FILE, ActivationStep.CHECKING, ActivationStep.REFUSED -> 1
    ActivationStep.CODE, ActivationStep.ACTIVATED -> 2
    ActivationStep.NAME, ActivationStep.APPLY_FAILED -> 3
    ActivationStep.CALC_CODE -> 4
    ActivationStep.READY -> 5
  }

  /** Step 1's ring draws itself while the file is checked; step 2's while the code is derived. */
  fun ringDrawing(): Boolean = (step == ActivationStep.CHECKING) || (step == ActivationStep.CODE && busy)

  /** Step 1's drop area says "Placed on this laptop" while the preinstalled file is checked. */
  fun dropAreaPreinstalled(): Boolean = step == ActivationStep.CHECKING && file?.preinstalled == true

  /** Step 2's file card names the preinstalled file as "Placed on this laptop". */
  fun fileCardPreinstalled(): Boolean = file?.preinstalled == true

  fun codeFieldState(): CodeFieldState = when {
    wrongCode -> CodeFieldState.WRONG
    ActivationCodeInput.isComplete(code) -> CodeFieldState.COMPLETE
    else -> CodeFieldState.EMPTY
  }

  /** Step 3's network row: the lock wherever the mode is fixed (all but `tor_optional`). */
  fun activatedRow(): ActivatedRow? = summary?.let { ActivatedRow(it.networkMode, it.networkMode != NetworkMode.TOR_OPTIONAL) }

  /** Step 4's initial: the first letter of the name, upper case, or a question mark. */
  fun initial(): String = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

  /** Step 5's network line: connections through Tor unless the mode is `direct`. */
  fun readyViaTor(): Boolean = summary?.networkMode != NetworkMode.DIRECT

  companion object {
    // the design file's timing (activation-desktop-v2: choose() 1100 ms, the preinstalled file 2600 ms);
    // Desktop 08 asks for at least 700 ms
    const val CHECKING_MS = 1_100L
    const val PREINSTALLED_CHECKING_MS = 2_600L
    const val WRONG_CODE_DELAY_MS = 2_000L
    const val MAX_NAME_LENGTH = 40
    // One byte more than the format allows, so a larger file is refused as too large
    const val MAX_READ_BYTES = 65_536 + 1
    const val PREINSTALLED_NAME = "messenger.sxact"
    /** The steps of the progress (activation-desktop-v4: "Step n of 5"). */
    const val STEPS = 5
    /** After the calculator closed into the plate, the next scene cuts in (the design file's 420 ms). */
    const val CODE_CLOSE_MS = 420L
    private val BACK_STEPS = setOf(ActivationStep.FILE, ActivationStep.CHECKING, ActivationStep.REFUSED, ActivationStep.CODE)
  }
}
