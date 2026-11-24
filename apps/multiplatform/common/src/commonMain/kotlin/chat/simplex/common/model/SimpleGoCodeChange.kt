package chat.simplex.common.model

import androidx.compose.runtime.mutableStateOf

/** The version of SimpleGo, shown on the About page and in the title of What's New. */
const val SIMPLEGO_VERSION = "1.0"

/**
 * SimpleGo: the change of the calculator code as the settings see it. The settings show the
 * hint page, open the calculator as a circle from the plate and show the done page; the Android
 * app runs the calculator in its code change mode ([openCalculator]) and reports the end
 * ([returned]). No code is ever held here. State is read and written on the main thread.
 */
object SimpleGoCodeChange {
  enum class Phase { IDLE, OPENING, IN_CALCULATOR, CLOSING }

  val phase = mutableStateOf(Phase.IDLE)

  /** The last flow set the new code; the settings then show the done page. */
  val succeeded = mutableStateOf(false)

  /** Set by the Android app: puts the calculator in front in its code change mode. */
  @Volatile
  var openCalculator: () -> Unit = {}

  /** The circle covers the screen: the calculator takes over. */
  fun calculatorShown() {
    phase.value = Phase.IN_CALCULATOR
    openCalculator()
  }

  /** The calculator handed back, with the new code set or aborted with nothing changed. */
  fun returned(success: Boolean) {
    if (phase.value == Phase.IDLE) return
    succeeded.value = success
    phase.value = Phase.CLOSING
  }

  fun closed() {
    phase.value = Phase.IDLE
  }

  /** On lock: the flow is over, nothing changed. */
  fun clear() {
    phase.value = Phase.IDLE
    succeeded.value = false
  }
}

/** SimpleGo: what the settings read from the phone; the defaults show nothing as in force. */
object SimpleGoSettingsHooks {
  /** The stored network mode is "Nur Tor". */
  @Volatile
  var torOnly: () -> Boolean = { false }
}
