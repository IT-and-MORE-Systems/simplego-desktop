package chat.simplex.common.platform

import chat.simplex.common.model.*
import chat.simplex.common.simplexWindowState
import chat.simplex.common.views.database.deleteOldChatArchive
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.onboarding.OnboardingStage
import chat.simplex.common.views.remote.LAPTOP_LINK_ENABLED
import java.util.*
import chat.simplex.res.*
import java.io.File

actual val appPlatform = AppPlatform.DESKTOP

actual val deviceName = generalGetString(MR.strings.desktop_device)

actual fun isAppVisibleAndFocused() = simplexWindowState.windowFocused.value

@Suppress("ConstantLocale")
val defaultLocale: Locale = Locale.getDefault()

fun initApp() {
  ntfManager = object : NtfManager() {
    override fun hasNotificationsForChat(chatId: String): Boolean = chat.simplex.common.model.NtfManager.hasNotificationsForChat(chatId)
    override fun cancelNotificationsForChat(chatId: String) = chat.simplex.common.model.NtfManager.cancelNotificationsForChat(chatId)
    override fun cancelNotificationsForUser(userId: Long) = chat.simplex.common.model.NtfManager.cancelNotificationsForUser(userId)
    override fun displayNotification(user: UserLike, chatId: String, displayName: String, msgText: String, image: String?, actions: List<Pair<NotificationAction, () -> Unit>>) = chat.simplex.common.model.NtfManager.displayNotification(user, chatId, displayName, msgText, image, actions)
    override fun androidCreateNtfChannelsMaybeShowAlert() {}
    override fun cancelAllNotifications() = chat.simplex.common.model.NtfManager.cancelAllNotifications()
    override fun showMessage(title: String, text: String) = chat.simplex.common.model.NtfManager.showMessage(title, text)
  }
  applyAppLocale()
  leaveLinkAMobileStage()
  resetDeveloperPreferences()
  deleteOldChatArchive()
  if (DatabaseUtils.ksSelfDestructPassword.get() == null) {
    initChatControllerOnStart()
  }
  // LALAL
  //testCrypto()
}

//fun discoverVlcLibs(path: String) {
//  uk.co.caprica.vlcj.binding.LibC.INSTANCE.setenv("VLC_PLUGIN_PATH", path, 1)
//}

// SENTINEL X: an interrupted upstream first start can leave the pairing stage in the settings file. The pairing
// screen starts a listener on the local network, so with the laptop link off the first start begins again.
private fun leaveLinkAMobileStage() {
  val onboardingStage = ChatController.appPrefs.onboardingStage
  if (!LAPTOP_LINK_ENABLED && onboardingStage.get() == OnboardingStage.LinkAMobile) {
    onboardingStage.set(OnboardingStage.Step1_SimpleXInfo)
  }
}

// SENTINEL X: there are no developer tools on the desktop, so developer behaviour from the settings of an earlier
// SimpleX install would stay on without a switch. Set back to the defaults before the chat controller starts.
private fun resetDeveloperPreferences() {
  val prefs = ChatController.appPrefs
  listOf(prefs.developerTools, prefs.showInternalErrors, prefs.showSlowApiCalls, prefs.terminalAlwaysVisible, prefs.confirmDBUpgrades).forEach {
    if (it.get()) it.set(false)
  }
  if (prefs.logLevel.get() != LogLevel.WARNING) prefs.logLevel.set(LogLevel.WARNING)
}

private fun applyAppLocale() {
  val lang = ChatController.appPrefs.appLanguage.get()
  if (lang == null || lang == Locale.getDefault().language) return
  Locale.setDefault(Locale.forLanguageTag(lang))
}
