package chat.simplex.common.platform

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.app.ActivityOptionsCompat

/**
 * Set while a system picker, document creation or camera capture that the app started for a
 * result is in front, so that the app going to the background then does not lock the
 * messenger. It ends when the result arrives, and the exemption ends at the latest
 * [MAX_EXEMPTION_MS] after the launch. Every launcher that opens another app for a result is
 * created with [rememberLauncherForResult].
 */
object ForResultLaunch {
  const val MAX_EXEMPTION_MS = 60_000L

  @Volatile
  var active: Boolean = false
    private set

  // SystemClock.elapsedRealtime() of the launch
  @Volatile
  private var startedAt: Long = 0

  /** Time left of the exemption in milliseconds, 0 if there is none. */
  fun exemptionLeftMs(): Long =
    if (!active) 0 else (MAX_EXEMPTION_MS - (SystemClock.elapsedRealtime() - startedAt)).coerceAtLeast(0)

  fun started() {
    startedAt = SystemClock.elapsedRealtime()
    active = true
  }

  fun finished() {
    active = false
  }
}

/** [rememberLauncherForActivityResult] that marks the launch in [ForResultLaunch]. */
@Composable
fun <I, O> rememberLauncherForResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ActivityResultLauncher<I> {
  val launcher = rememberLauncherForActivityResult(contract) {
    ForResultLaunch.finished()
    onResult(it)
  }
  return remember(launcher) { ForResultLauncher(launcher) }
}

private class ForResultLauncher<I>(private val launcher: ActivityResultLauncher<I>) : ActivityResultLauncher<I>() {
  override val contract: ActivityResultContract<I, *>
    get() = launcher.contract

  override fun launch(input: I, options: ActivityOptionsCompat?) {
    ForResultLaunch.started()
    try {
      launcher.launch(input, options)
    } catch (e: Throwable) {
      // Nothing was started, for example no app handles the intent
      ForResultLaunch.finished()
      throw e
    }
  }

  override fun unregister() {
    launcher.unregister()
  }
}
