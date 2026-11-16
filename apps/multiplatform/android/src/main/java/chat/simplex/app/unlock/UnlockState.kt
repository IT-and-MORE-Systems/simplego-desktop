package chat.simplex.app.unlock

import android.content.Intent
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf

/**
 * Whether the messenger may be shown. In memory only: a new process starts locked.
 * Used on the main thread only.
 */
object UnlockState {
  private val unlockedState = mutableStateOf(false)

  val unlocked: State<Boolean> get() = unlockedState

  val isUnlocked: Boolean get() = unlockedState.value

  // The intent that started the messenger while it was locked, processed after the unlock
  private var pendingIntent: Intent? = null

  /** Only after the unlock code was verified on "=" or was just set on first start. */
  internal fun unlock() {
    unlockedState.value = true
  }

  fun lock() {
    unlockedState.value = false
  }

  fun rememberIntent(intent: Intent) {
    pendingIntent = intent
  }

  fun takeIntent(): Intent? = pendingIntent.also { pendingIntent = null }
}
