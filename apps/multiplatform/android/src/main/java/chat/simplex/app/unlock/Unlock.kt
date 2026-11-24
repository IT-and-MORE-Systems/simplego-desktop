package chat.simplex.app.unlock

import android.app.Activity
import android.app.ActivityOptions
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import chat.simplex.app.MainActivity
import chat.simplex.app.setup.FirstEntry
import chat.simplex.app.setup.SetupActivity
import chat.simplex.app.setup.SetupCode
import chat.simplex.app.setup.SetupCommit
import chat.simplex.app.setup.SetupSession
import chat.simplex.app.setup.SetupSession.CalculatorStep
import chat.simplex.common.model.ChatModel
import chat.simplex.common.model.SentinelServerCheck
import chat.simplex.common.model.SimpleGoCodeChange
import chat.simplex.common.model.SimpleGoSecurityCentre
import chat.simplex.common.platform.ForResultLaunch
import chat.simplex.common.views.helpers.AlertManager
import chat.simplex.common.views.helpers.ModalManager
import com.android.calculator2.Calculator
import com.android.calculator2.FormulaHook
import java.io.File
import java.lang.ref.WeakReference

/**
 * The app opens as the calculator, the root of the app task. The messenger ([MainActivity])
 * is started on top of it in the same task only after the unlock code was entered and "="
 * was pressed, or once by the setup assistant right after it stored the unlock code. It is locked again as soon as the app goes to the background or the screen
 * turns off.
 */
object Unlock {
  private const val URI_GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or
      Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
      Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
      Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

  const val UNLOCK_CODE_FILE = "unlock_code.bin"

  lateinit var store: UnlockCodeStore
    private set

  private lateinit var hook: UnlockHook

  private val main = Handler(Looper.getMainLooper())

  // End of a picker exemption while the app is in the background: lock if it is still there
  private val exemptionEnded = Runnable {
    if (!ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) lock()
  }

  // Every activity of the app that is not part of the calculator, finished on lock
  private val messengerActivities = LinkedHashSet<Activity>()

  // The calculator while it is in front, for the cancel action of the setup banner
  private var resumedCalculator: WeakReference<Activity>? = null

  // The messenger activity while it is in front, for the code change of the settings
  private var resumedMessenger: WeakReference<Activity>? = null

  // The lock on leaving the app (activity callbacks and the process lifecycle) and on screen off
  @Volatile
  private var onLeaveInstalled = false
  @Volatile
  private var onScreenOffInstalled = false

  /** Both parts of the lock are registered; read by the security centre. */
  val installed: Boolean get() = onLeaveInstalled && onScreenOffInstalled

  fun install(app: Application) {
    store = UnlockCodeStore(File(app.noBackupFilesDir, UNLOCK_CODE_FILE), KeystoreRecordCipher(app))
    hook = UnlockHook(app, store, Activation.store(app), ::openMessenger, ::startSetup, ::setupCodeEntered, ::returnToSetup)
    FormulaHook.Registry.set(hook)
    app.registerActivityLifecycleCallbacks(object : ActivityCallbacks() {
      override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity is CodeChangeCalculator) CodeChange.calculatorCreated(activity)
        else if (!isCalculator(activity)) messengerActivities.add(activity)
      }

      override fun onActivityResumed(activity: Activity) {
        if (isCalculator(activity)) resumedCalculator = WeakReference(activity) else resumedMessenger = WeakReference(activity)
      }

      override fun onActivityPaused(activity: Activity) {
        if (resumedCalculator?.get() === activity) resumedCalculator = null
        if (resumedMessenger?.get() === activity) resumedMessenger = null
      }

      override fun onActivityDestroyed(activity: Activity) {
        messengerActivities.remove(activity)
        CodeChange.calculatorDestroyed(activity)
      }
    })
    // The app went to the background: dispatched by ProcessLifecycleOwner when its last activity stopped.
    // While a picker or camera started for a result is in front, the lock waits until the result
    // arrives (the app comes back, ON_START cancels the timer) or the exemption ends after 60 s.
    ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_STOP -> {
          val left = ForResultLaunch.exemptionLeftMs()
          if (left > 0) main.postDelayed(exemptionEnded, left) else lock()
        }
        Lifecycle.Event.ON_START -> main.removeCallbacks(exemptionEnded)
        else -> {}
      }
    })
    onLeaveInstalled = true
    // Screen off locks without exception
    ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_SCREEN_OFF) lock()
      }
    }, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    onScreenOffInstalled = true
  }

  /**
   * Locks and finishes every messenger activity at once, so that the calculator, the task root,
   * is the next view. Nothing is started from the background.
   */
  fun lock() {
    main.removeCallbacks(exemptionEnded)
    ForResultLaunch.finished()
    if (::hook.isInitialized) hook.clear()
    // A setup in progress is dropped; it starts again from the activation code
    SetupSession.clear()
    // The results of the security centre are for this unlock only
    SimpleGoSecurityCentre.clear()
    // A code change in progress ends with nothing changed
    CodeChange.clear()
    val wasUnlocked = UnlockState.isUnlocked
    UnlockState.lock()
    messengerActivities.toList().forEach { if (!it.isFinishing) it.finish() }
    if (wasUnlocked) clearMessengerUi()
  }

  // In-memory UI state that would otherwise be shown again after the next unlock.
  // The open chat and its draft are kept, as when the activity is recreated.
  private fun clearMessengerUi() {
    ModalManager.closeAllModalsEverywhere()
    AlertManager.shared.hideAllAlerts()
    // The failed server check message was among them: the next tap must show it again
    SentinelServerCheck.messageCleared()
    AlertManager.privacySensitive.hideAllAlerts()
    ChatModel.fullscreenGalleryVisible.value = false
    ChatModel.sharedContent.value = null
  }

  private fun isCalculator(activity: Activity): Boolean =
    activity.javaClass.name.startsWith("com.android.calculator2.") || activity is CodeChangeCalculator

  /** The activation code and "=" were typed in the calculator: the setup assistant starts. */
  private fun startSetup(activity: Activity) {
    SetupSession.start()
    activity.startActivity(Intent(activity, SetupActivity::class.java))
  }

  /**
   * "=" in setup mode: the assistant gets [code] through memory, never through the intent. A
   * first entry that is not weak stays in the calculator, which asks for the confirmation at once.
   */
  private fun setupCodeEntered(activity: Activity, code: String) {
    if (SetupSession.calculatorStep == CalculatorStep.SET && SetupCode.checkFirst(code) { false } == FirstEntry.OK) {
      SetupSession.acceptFirstCode(activity.applicationContext, code, ::showSetup)
      return
    }
    SetupSession.codeEntered(code)
    activity.startActivity(Intent(activity, SetupActivity::class.java))
  }

  /** The cancel action of the setup banner: back to the assistant without a code. */
  private fun returnToSetup() {
    SetupSession.cancelCalculator()
    showSetup()
  }

  // The assistant on top of the calculator in front
  private fun showSetup() {
    val calculator = resumedCalculator?.get() ?: return
    if (SetupSession.active) calculator.startActivity(Intent(calculator, SetupActivity::class.java))
  }

  /**
   * The code change of the settings: a calculator of its own ([CodeChangeCalculator]) on top of the messenger in front,
   * in the code change mode, without a transition (the settings drew the circle). The calculator
   * root of the task stays where it is.
   */
  fun startCodeChange() {
    val messenger = resumedMessenger?.get()
    if (messenger == null || !UnlockState.isUnlocked) {
      SimpleGoCodeChange.returned(false)
      return
    }
    CodeChange.begin(store, Activation.store(messenger.applicationContext))
    val options = ActivityOptions.makeCustomAnimation(messenger, 0, 0).toBundle()
    messenger.startActivity(Intent(messenger, CodeChangeCalculator::class.java), options)
  }

  /** Unlocks and starts the messenger on top of [activity], with the intent that was held back while locked. */
  fun openMessenger(activity: Activity) {
    // The upstream onboarding never shows once the setup is done
    SetupCommit.completeIfCommitted(activity.applicationContext)
    UnlockState.unlock()
    val pending = UnlockState.takeIntent()
    val intent = if (pending != null) {
      Intent(pending).setClass(activity, MainActivity::class.java).also { it.flags = pending.flags and URI_GRANT_FLAGS }
    } else {
      Intent(activity, MainActivity::class.java)
    }
    activity.startActivity(intent)
  }

  /**
   * Called by the messenger while locked: keeps [intent] in memory for the time after the
   * unlock, shows the calculator and finishes [activity] before it draws anything.
   */
  fun showCalculator(activity: Activity, intent: Intent?) {
    val calculator = Intent(activity, Calculator::class.java)
    if (intent != null && isForwardable(intent)) {
      UnlockState.rememberIntent(Intent(intent))
      // Shared content: the calculator holds the URI grants until the messenger receives the intent
      val clip: ClipData? = intent.clipData
      if (clip != null) {
        calculator.clipData = clip
        calculator.addFlags(intent.flags and URI_GRANT_FLAGS)
      }
    }
    activity.startActivity(calculator)
    activity.finish()
    @Suppress("DEPRECATION")
    activity.overridePendingTransition(0, 0)
  }

  private fun isForwardable(intent: Intent): Boolean =
    intent.action != null && intent.action != Intent.ACTION_MAIN &&
        (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0

  abstract class ActivityCallbacks : Application.ActivityLifecycleCallbacks {
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
  }
}
