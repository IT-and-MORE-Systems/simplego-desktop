package chat.simplex.common.simplego.desktop

import chat.simplex.common.model.ChatController
import chat.simplex.common.model.SharedPreference
import chat.simplex.common.platform.settings

/**
 * The developer tools with the chat console (Briefing Desktop 17, section 6). Until the admin tool
 * can fix them for a customer, a release build (the test key not trusted) has them fixed off; only a
 * test build offers the switch, off by default. An install that had them on from B15 is moved to off once.
 */
object DesktopDeveloperTools {
  const val MOVED_OFF = "SimpleGoDeveloperToolsOffOnce"

  val switchable: Boolean get() = DesktopActivationKeys.testKeyTrusted

  fun applyAtStart() = apply(switchable, ChatController.appPrefs.developerTools, { settings.getBoolean(MOVED_OFF, false) }, { settings.putBoolean(MOVED_OFF, true) })

  fun apply(switchable: Boolean, tools: SharedPreference<Boolean>, moved: () -> Boolean, markMoved: () -> Unit) {
    if (!switchable) {
      if (tools.get()) tools.set(false)
      return
    }
    if (!moved()) {
      if (tools.get()) tools.set(false)
      markMoved()
    }
  }
}
