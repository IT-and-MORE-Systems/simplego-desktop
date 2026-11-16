package chat.simplex.app.unlock

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import chat.simplex.app.MainActivity
import com.android.calculator2.Calculator
import com.android.calculator2.FormulaHook
import java.io.File

/**
 * The app opens as the calculator, the root of the app task. The messenger ([MainActivity])
 * is started on top of it in the same task only after the unlock code was entered and "="
 * was pressed.
 */
object Unlock {
  private const val URI_GRANT_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or
      Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
      Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
      Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

  lateinit var store: UnlockCodeStore
    private set

  fun install(app: Application) {
    store = UnlockCodeStore(File(app.noBackupFilesDir, "unlock_code.bin"), KeystoreRecordCipher(app))
    FormulaHook.Registry.set(UnlockHook(store, ::openMessenger))
    app.registerActivityLifecycleCallbacks(object : ActivityCallbacks() {
      override fun onActivityStarted(activity: Activity) {
        // First start: the unlock code is set before anything else
        if (activity is Calculator && !store.hasCode()) {
          activity.startActivity(Intent(activity, SetUnlockCodeActivity::class.java))
        }
      }
    })
  }

  /** Unlocks and starts the messenger on top of [activity], with the intent that was held back while locked. */
  fun openMessenger(activity: Activity) {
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
