package chat.simplex.common.platform

import chat.simplex.common.model.*
import chat.simplex.common.simplexWindowState
import chat.simplex.common.simplego.desktop.DesktopDeveloperTools
import chat.simplex.common.simplego.desktop.DesktopDisguise
import chat.simplex.common.simplego.desktop.DesktopDisguiseSettings
import chat.simplex.common.simplego.desktop.DesktopFirstStart
import chat.simplex.common.simplego.desktop.DesktopLegacyData
import chat.simplex.common.ui.theme.DefaultTheme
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
    // SimpleGo: while the calculator shows, no notification at all, not even a neutral one (Briefing Desktop 17)
    override fun displayNotification(user: UserLike, chatId: String, displayName: String, msgText: String, image: String?, actions: List<Pair<NotificationAction, () -> Unit>>) {
      if (DesktopDisguise.notificationsAllowed()) chat.simplex.common.model.NtfManager.displayNotification(user, chatId, displayName, msgText, image, actions)
    }
    override fun androidCreateNtfChannelsMaybeShowAlert() {}
    override fun cancelAllNotifications() = chat.simplex.common.model.NtfManager.cancelAllNotifications()
    override fun showMessage(title: String, text: String) {
      if (DesktopDisguise.notificationsAllowed()) chat.simplex.common.model.NtfManager.showMessage(title, text)
    }
  }
  applyAppLocale()
  leaveLinkAMobileStage()
  resetDeveloperPreferences()
  startDarkByDefault()
  deleteOldChatArchive()
  // SimpleGo: the developer tools are fixed off in a release build (Briefing Desktop 17, section 6)
  DesktopDeveloperTools.applyAtStart()
  // SimpleGo: the data key decides what starts (Briefing Desktop 17). With a calculator code nothing of the
  // messenger runs until the code was typed once: no chat core, no network, no notification.
  DesktopDisguise.prepare(DesktopDisguiseSettings, DesktopLegacyData, ::startMessenger)
  // LALAL
  //testCrypto()
}

/** The messenger: the activation, the main window and the chat core, once the data key is open. */
private fun startMessenger() {
  // SimpleGo: the activation decides the first start and is applied at every start of the chat
  DesktopFirstStart.install()
  // SimpleGo: the main window after the activation (Briefing Desktop 11)
  chat.simplex.common.simplego.desktop.main.DesktopMainWindow.install()
  if (DatabaseUtils.ksSelfDestructPassword.get() == null) {
    DesktopFirstStart.initChatController()
  }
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

// SENTINEL X: developer behaviour from the settings of an earlier SimpleX install would stay on without a switch.
// Set back to the defaults before the chat controller starts. SimpleGo's settings (Help and about > Developer,
// Briefing Desktop 15) have switches for the developer tools and the confirmation of database upgrades: those
// two keep what the user chose.
private fun resetDeveloperPreferences() {
  val prefs = ChatController.appPrefs
  listOf(prefs.showInternalErrors, prefs.showSlowApiCalls, prefs.terminalAlwaysVisible).forEach {
    if (it.get()) it.set(false)
  }
  if (prefs.logLevel.get() != LogLevel.WARNING) prefs.logLevel.set(LogLevel.WARNING)
}

// SENTINEL X: the app starts in the dark SENTINEL X theme, whatever the system reports. The shared default of
// CurrentTheme is SYSTEM, which gives the light theme wherever no dark mode is detected (no gsettings, as under
// labwc). It is only written while the settings have no CurrentTheme at all, so a mode chosen in Appearance,
// System included, is kept. It runs before anything reads the theme (CurrentColors).
private const val CURRENT_THEME_PREF = "CurrentTheme" // AppPreferences.SHARED_PREFS_CURRENT_THEME

private fun startDarkByDefault() {
  if (!settings.hasKey(CURRENT_THEME_PREF)) {
    ChatController.appPrefs.currentTheme.set(DefaultTheme.SIMPLEX.themeName)
  }
}

private fun applyAppLocale() {
  val lang = ChatController.appPrefs.appLanguage.get()
  if (lang == null || lang == Locale.getDefault().language) return
  Locale.setDefault(Locale.forLanguageTag(lang))
}
