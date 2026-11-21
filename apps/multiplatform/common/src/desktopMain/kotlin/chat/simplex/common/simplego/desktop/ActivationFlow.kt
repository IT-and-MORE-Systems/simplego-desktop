package chat.simplex.common.simplego.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import chat.simplex.common.simplego.activation.*
import kotlinx.coroutines.*

/**
 * The steps of the activation at first start (design section 2). [dot] is the step dot that is
 * current, or null where no dots are shown.
 */
enum class ActivationStep(val dot: Int?) {
  FILE(0), CHECKING(0), REFUSED(0), CODE(1), ACTIVATED(2), NAME(3), READY(null), APPLY_FAILED(null)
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
  fun now(): Long
  suspend fun delay(millis: Long)
  /** Where the signature check and the key derivation run, off the UI thread. */
  val work: CoroutineDispatcher
}

/**
 * SimpleGo: the activation at first start (Briefing Desktop 08, sections 2 and 3). It decides what
 * is shown and does the work behind each step; [ActivationFlowView] draws it.
 *
 * - No record: step 1, or step 1b with the preinstalled file. A refused file, for any reason, is
 *   step 1c; the reason is only logged by name. An update file is refused here too.
 * - Step 2: the code in its display form ([ActivationCodeInput]); the import runs off the UI
 *   thread. A wrong code shows its message, and the button waits [WRONG_CODE_DELAY_MS]; nothing
 *   counts or stores wrong codes. A successful import writes the record, clears the code and
 *   shows step 3.
 * - With the record, a missing profile is step 4, also after a restart; an existing profile skips
 *   it. The chat is started for the profile, which applies the activation (start hook); a failed
 *   apply is the screen of section 2.9 until a retry succeeds.
 */
class ActivationFlow(private val env: ActivationFlowEnv, private val scope: CoroutineScope, activated: Boolean) {
  var activated by mutableStateOf(activated)
    private set
  var step by mutableStateOf(if (activated) ActivationStep.NAME else ActivationStep.FILE)
    private set
  /** The ring around the mark runs and the button waits. */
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
  /** Counts the shakes asked for, so each new one starts the animation again. */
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

  /** Called once before the window shows: the preinstalled file, if there is one, is checked at once. */
  fun start(): Job? {
    if (activated) return null
    val bytes = env.readPreinstalled() ?: return null
    return try {
      chooseFile(PREINSTALLED_NAME, bytes, preinstalled = true)
    } finally {
      bytes.fill(0)
    }
  }

  fun canChooseFile(): Boolean = !busy && (step == ActivationStep.FILE || step == ActivationStep.REFUSED)

  /** Step 1b: shown at least [MIN_CHECKING_MS], until the signature check answered. */
  fun chooseFile(name: String, bytes: ByteArray, preinstalled: Boolean = false): Job? {
    if (!canChooseFile() || activated) return null
    file?.wipe()
    val chosen = ChosenActivationFile(name, bytes.copyOf(MAX_READ_BYTES.coerceAtMost(bytes.size)), preinstalled)
    file = chosen
    wrongCode = false
    busy = true
    step = ActivationStep.CHECKING
    val started = env.now()
    return scope.launch {
      val verified = withContext(env.work) { VerifiedActivationFile.read(chosen.bytes(), env.trustedKeys()) }
      val left = MIN_CHECKING_MS - (env.now() - started)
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
    file?.wipe()
    file = null
    code = ""
    step = ActivationStep.REFUSED
    shakes++
  }

  fun onCodeChange(raw: String) {
    if (step != ActivationStep.CODE || busy) return
    code = ActivationCodeInput.format(raw)
    wrongCode = false
  }

  fun canActivate(): Boolean = step == ActivationStep.CODE && !busy && !coolingDown && ActivationCodeInput.isComplete(code)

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
            val record = ActivationRecord.fromActivation(payload)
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
        is ActivationResult.Refused -> if (result.reason == RefusalReason.WRONG_CODE || result.reason == RefusalReason.BAD_CODE) {
          busy = false
          wrongCode = true
          shakes++
          coolingDown = true
          env.delay(WRONG_CODE_DELAY_MS)
          coolingDown = false
        } else {
          busy = false
          refuse(result.reason)
        }
      }
    }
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
        step = ActivationStep.READY
      }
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
        step = ActivationStep.READY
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
          step = ActivationStep.READY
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

  companion object {
    const val MIN_CHECKING_MS = 700L
    const val WRONG_CODE_DELAY_MS = 2_000L
    const val MAX_NAME_LENGTH = 40
    // One byte more than the format allows, so a larger file is refused as too large
    const val MAX_READ_BYTES = 65_536 + 1
    const val PREINSTALLED_NAME = "messenger.sxact"
  }
}
