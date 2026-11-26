package chat.simplex.common.simplego.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.dataDir
import chat.simplex.common.simplego.unlock.CalculatorCode
import kotlinx.coroutines.*
import java.util.Base64
import java.util.concurrent.Executors

/** What the window shows at the start (Briefing Desktop 17, section 3). */
enum class StartStage {
  /** The calculator; nothing of the messenger runs until the code was typed once. */
  CALCULATOR,
  /** An activated install without a code: the code step in the activation panel, then the calculator. */
  SET_CODE,
  /** The messenger (or the activation of a new install), as before. */
  MESSENGER,
}

/** The disguise's settings in the app's settings file. */
interface DisguisePrefs {
  /** The user's choice: start as a calculator (default on). */
  var disguise: Boolean
  /** The date and the digits of the code, sealed under K; null without a code. */
  var codeInfo: String?
}

/** What an install of an earlier build left unencrypted, and the activation. */
interface LegacyData {
  /** Whether the database passphrase or the activation record is still stored in plain. */
  fun needsMigration(): Boolean
  /** Seals both under K, then removes the plain copies; K is in use. */
  fun migrate()
  fun activated(): Boolean
}

/**
 * The start (Briefing Desktop 17, sections 2 and 3). [decide] opens the data key where it can be
 * opened without the code and says what the window shows:
 *
 * - No `data-key.json`: a new K in a plain wrap; an install of an earlier build moves its plain
 *   passphrase and activation record under K.
 * - A switch that was interrupted between its two writes (both wraps): finished as the setting says,
 *   which is written between the two writes.
 * - A code wrap: the calculator; K stays unknown until the code is typed.
 * - Only the plain wrap: K is used; an activated install with the disguise on sets its code first.
 */
class DataKeyStart(private val store: DataKeyStore, private val prefs: DisguisePrefs, private val legacy: LegacyData) {
  fun decide(): StartStage {
    var stored = try {
      store.read()
    } catch (e: DataKeyException) {
      // a file that does not read opens with no code: the calculator stays, the data stays sealed
      Log.e(TAG, "Data key: ${e.message}")
      return StartStage.CALCULATOR
    }
    if (stored == null) {
      val k = store.create()
      try {
        DataKey.use(k)
      } finally {
        k.fill(0)
      }
      if (legacy.needsMigration()) legacy.migrate()
      return afterPlain()
    }
    if (stored.hasCode && stored.hasPlain) {
      store.removeWraps(if (prefs.disguise) DataKeyStore.KIND_PLAIN else DataKeyStore.KIND_CODE)
      stored = store.read() ?: return StartStage.CALCULATOR
    }
    if (stored.hasCode) {
      if (!prefs.disguise) prefs.disguise = true
      return StartStage.CALCULATOR
    }
    val k = store.openPlain() ?: return StartStage.CALCULATOR
    try {
      DataKey.use(k)
    } finally {
      k.fill(0)
    }
    // a migration that stopped half way finishes now
    if (legacy.needsMigration()) legacy.migrate()
    return afterPlain()
  }

  private fun afterPlain(): StartStage = if (prefs.disguise && legacy.activated()) StartStage.SET_CODE else StartStage.MESSENGER
}

object DisguiseRules {
  /** No notification at all while the calculator shows (before the first unlock, the view lock) or the code step. */
  fun notificationsAllowed(stage: StartStage, viewLocked: Boolean): Boolean = stage == StartStage.MESSENGER && !viewLocked
}

/** The date a code was set (UTC seconds) and the digits of its two numbers. */
data class CodeInfo(val setAt: Long, val first: Int, val second: Int) {
  val strength: CalculatorCode.Strength
    get() = when {
      minOf(first, second) >= 6 -> CalculatorCode.Strength.STRONG
      minOf(first, second) >= 4 -> CalculatorCode.Strength.MEDIUM
      else -> CalculatorCode.Strength.WEAK
    }

  companion object {
    fun of(normalized: String, setAt: Long): CodeInfo {
      val op = normalized.indexOfFirst { it == '+' || it == '-' || it == '*' || it == '/' }
      return CodeInfo(setAt, op, normalized.length - op - 1)
    }
  }
}

/**
 * The changes of the code and of the switch (sections 2, 4 and 5). Each writes the new file
 * completely before the old one is replaced; the switches write the setting between their two writes.
 * [code] is always a valid normalized code.
 */
class DisguiseKeys(private val store: DataKeyStore, private val prefs: DisguisePrefs, private val now: () -> Long = { System.currentTimeMillis() / 1000 }) {
  /** Whether the data key has a code wrap: the disguise is on in the backend. */
  fun hasCode(): Boolean = try {
    store.read()?.hasCode == true
  } catch (e: DataKeyException) {
    false
  }

  /** Unwraps K with [code] and uses it; false for a wrong code. */
  fun unlock(code: String): Boolean {
    val k = store.unlock(code) ?: return false
    try {
      DataKey.use(k)
    } finally {
      k.fill(0)
    }
    return true
  }

  /** Whether [code] opens the code wrap; K is not changed. */
  fun verify(code: String): Boolean {
    val k = store.unlock(code) ?: return false
    k.fill(0)
    return true
  }

  /** The first code (activation, migration, switching on): the code wrap, the setting, then the plain wrap removed. */
  fun setCode(code: String) {
    val k = DataKey.copy() ?: throw IllegalStateException("the data key is locked")
    try {
      store.addCodeWrap(k, code)
      prefs.disguise = true
      store.removeWraps(DataKeyStore.KIND_PLAIN)
      saveInfo(code)
    } finally {
      k.fill(0)
    }
  }

  /** Switching off: [code] is checked, the plain wrap written, the setting, then the code wrap removed. */
  fun switchOff(code: String): Boolean {
    val k = store.unlock(code) ?: return false
    try {
      store.addPlainWrap(k)
      prefs.disguise = false
      store.removeWraps(DataKeyStore.KIND_CODE)
      prefs.codeInfo = null
      return true
    } finally {
      k.fill(0)
    }
  }

  /** A new code: the new code wrap replaces the old one. */
  fun changeCode(newCode: String) {
    val k = DataKey.copy() ?: throw IllegalStateException("the data key is locked")
    try {
      store.changeCode(k, newCode)
      saveInfo(newCode)
    } finally {
      k.fill(0)
    }
  }

  /** The date and the digits of the code, readable only with K. */
  fun info(): CodeInfo? {
    val sealed = prefs.codeInfo?.let {
      try {
        Base64.getDecoder().decode(it)
      } catch (e: IllegalArgumentException) {
        null
      }
    } ?: return null
    val plain = DataKey.open(INFO_PURPOSE, sealed) ?: return null
    try {
      val parts = String(plain, Charsets.US_ASCII).split(' ')
      if (parts.size != 3) return null
      return CodeInfo(parts[0].toLongOrNull() ?: return null, parts[1].toIntOrNull() ?: return null, parts[2].toIntOrNull() ?: return null)
    } finally {
      plain.fill(0)
    }
  }

  private fun saveInfo(code: String) {
    val i = CodeInfo.of(code, now())
    val plain = "${i.setAt} ${i.first} ${i.second}".toByteArray(Charsets.US_ASCII)
    prefs.codeInfo = Base64.getEncoder().encodeToString(DataKey.seal(INFO_PURPOSE, plain))
  }

  companion object {
    const val INFO_PURPOSE = "calculator-code"
  }
}

/**
 * SimpleGo: the calculator disguise of the running app (Briefing Desktop 17). It holds what the
 * window shows ([stage], [viewLocked]), runs every code check on one background thread, so a right
 * and a wrong code look the same on screen, and starts the messenger once the code was typed.
 */
object DesktopDisguise {
  var stage by mutableStateOf(StartStage.MESSENGER)
    private set
  /** The view lock after the first unlock: the calculator over the running messenger. */
  var viewLocked by mutableStateOf(false)
    private set
  /** The disguise is on: a code wrap exists (or the code is being set). */
  var enabled by mutableStateOf(true)
    private set
  /** Changes when the code or the switch changed, so the settings read the code's info again. */
  var revision by mutableStateOf(0)
    private set

  /** The calculator's state of this run: kept while the app runs, never stored. */
  val calculator = CalculatorState()

  private lateinit var prefs: DisguisePrefs
  private lateinit var keys: DisguiseKeys
  private var startMessenger: () -> Unit = {}
  private val checks = Executors.newSingleThreadExecutor { r -> Thread(r, "simplego-code-check").apply { isDaemon = true } }.asCoroutineDispatcher()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var messengerStarted = false

  /** At start, before anything of the messenger: opens what can be opened and decides the first screen. */
  fun prepare(prefs: DisguisePrefs, legacy: LegacyData, startMessenger: () -> Unit) {
    this.prefs = prefs
    this.startMessenger = startMessenger
    calculator.onEquals = ::onEquals
    val store = DataKeyStore(dataDir)
    keys = DisguiseKeys(store, prefs)
    stage = DataKeyStart(store, prefs, legacy).decide()
    enabled = prefs.disguise
    CalculatorLauncher.follow(enabled)
    if (stage == StartStage.MESSENGER) openMessenger()
  }

  private fun openMessenger() {
    stage = StartStage.MESSENGER
    if (messengerStarted) return
    messengerStarted = true
    startMessenger()
  }

  /** The calculator's "=" ended [input]: a valid code is checked in the background; the result shows either way. */
  fun onEquals(input: String) {
    val code = CalculatorCode.normalize(input, null, ',')
    if (!CalculatorCode.isValid(code)) return
    if (stage != StartStage.CALCULATOR && !viewLocked) return
    scope.launch {
      val opened = withContext(checks) {
        if (stage == StartStage.CALCULATOR) keys.unlock(code) else keys.verify(code)
      }
      if (!opened) return@launch
      calculator.forget(input)
      viewLocked = false
      if (stage == StartStage.CALCULATOR) openMessenger()
    }
  }

  /** The double click on GO, the lock after inactivity, the lid: the calculator shows; nothing with the disguise off. */
  fun lockView() {
    // a new install has no code until step 5 of the activation: nothing could open the calculator again
    if (!enabled || stage != StartStage.MESSENGER || !keys.hasCode()) return
    calculator.clearDisplay()
    viewLocked = true
  }

  /** Whether a notification may show: only while the messenger is open and not locked. */
  fun notificationsAllowed(): Boolean = DisguiseRules.notificationsAllowed(stage, viewLocked)

  /** Whether the window shows the messenger to the user now (not the calculator, not the code step). */
  val messengerVisible: Boolean get() = stage == StartStage.MESSENGER && !viewLocked

  /** Whether the activation of a new install asks for the code (step 5): the disguise is on and has no code yet. */
  fun codeStepWanted(): Boolean = prefs.disguise && !keys.hasCode()

  suspend fun verify(code: String): Boolean = withContext(checks) { keys.verify(code) }

  /** Sets the first code (activation step 5, the code step of an existing install, switching on). */
  suspend fun setCode(code: String): Boolean = withContext(checks) {
    try {
      keys.setCode(code)
      true
    } catch (e: Exception) {
      Log.e(TAG, "Data key: the code could not be set, ${e.javaClass.simpleName}")
      false
    }
  }.also { ok ->
    if (ok) {
      enabled = true
      revision++
      CalculatorLauncher.follow(true)
    }
  }

  /** The code step of an existing install is done: K is forgotten and the calculator shows; the code opens it. */
  fun codeStepDone() {
    if (stage != StartStage.SET_CODE) return
    DataKey.forget()
    stage = StartStage.CALCULATOR
  }

  suspend fun changeCode(newCode: String): Boolean = withContext(checks) {
    try {
      keys.changeCode(newCode)
      true
    } catch (e: Exception) {
      Log.e(TAG, "Data key: the code could not be changed, ${e.javaClass.simpleName}")
      false
    }
  }.also { if (it) revision++ }

  suspend fun switchOff(code: String): Boolean = withContext(checks) {
    try {
      keys.switchOff(code)
    } catch (e: Exception) {
      Log.e(TAG, "Data key: the disguise could not be switched off, ${e.javaClass.simpleName}")
      false
    }
  }.also { ok ->
    if (ok) {
      enabled = false
      viewLocked = false
      revision++
      CalculatorLauncher.follow(false)
    }
  }

  fun info(): CodeInfo? = if (::keys.isInitialized) keys.info() else null
}
