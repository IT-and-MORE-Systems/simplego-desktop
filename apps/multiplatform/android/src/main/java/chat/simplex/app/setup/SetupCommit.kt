package chat.simplex.app.setup

import android.content.Context
import chat.simplex.app.TAG
import chat.simplex.app.servers.BuiltInServers
import chat.simplex.app.unlock.Activation
import chat.simplex.app.unlock.Unlock
import chat.simplex.common.model.ChatController
import chat.simplex.common.model.Profile
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.chatModel
import chat.simplex.common.platform.platform
import chat.simplex.common.views.onboarding.OnboardingStage
import chat.simplex.common.views.onboarding.setLastVersionDefault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The commit point of the setup assistant, after the confirmation matched, in this order:
 * 1. the chat profile with the given name (the upstream create profile API), with the built-in
 *    servers set before the chat starts ([BuiltInServers]),
 * 2. the unlock code record: from here the setup counts as done,
 * 3. the activation record and its Keystore key are deleted,
 * 4. the upstream onboarding is marked as complete.
 *
 * Each step can be repeated: a profile from an earlier attempt is reused and renamed, so a
 * retry never creates a second profile. If the app stops after step 2, [completeIfCommitted]
 * finishes steps 3 and 4 at the next start and before the messenger opens.
 * Operator conditions are not accepted and the notification mode is not changed.
 */
object SetupCommit {
  /** Runs the commit point; false if a step failed (the error page offers a retry). */
  suspend fun run(context: Context, name: String, code: String): Boolean {
    if (!createProfile(name)) return false
    val stored = withContext(Dispatchers.Default) {
      try {
        Unlock.store.setCode(code)
        true
      } catch (e: Exception) {
        Log.e(TAG, "SetupCommit: cannot store the unlock code: ${e.javaClass.simpleName}")
        false
      }
    }
    if (!stored) return false
    if (!deleteActivation(context)) return false
    SetupLanguage.storeDefault()
    completeOnboarding()
    // As after the upstream onboarding: the background service notice and the service start
    platform.androidChatInitializedAndStarted()
    return true
  }

  /**
   * Steps 3 and 4 when the setup is done but did not get that far (the app stopped after the
   * unlock code was stored). Also completes the upstream onboarding of installs that got
   * their unlock code before this setup existed, so that it never shows once the setup is done.
   */
  fun completeIfCommitted(context: Context) {
    if (!Activation.setupDone(context)) return
    if (File(context.noBackupFilesDir, Activation.FILE).exists()) deleteActivation(context)
    completeOnboarding()
  }

  private suspend fun createProfile(name: String): Boolean {
    val controller = ChatController
    if (!controller.hasChatCtrl()) {
      Log.e(TAG, "SetupCommit: the chat database is not open")
      return false
    }
    var user = controller.apiGetActiveUser(null)
    val created = user == null
    if (user == null) {
      user = controller.apiCreateActiveUser(null, Profile(name, "", null, null)) ?: return false
      // As upstream for new users: all files are encrypted, no indicator needed
      controller.appPrefs.privacyShowEncryption.set(false)
    }
    chatModel.currentUser.value = user
    chatModel.localUserCreated.value = true
    // The built-in servers instead of the operators, before the chat starts
    if (!BuiltInServers.apply()) {
      Log.e(TAG, "SetupCommit: cannot set the built-in servers")
      return false
    }
    if (chatModel.chatRunning.value != true) {
      try {
        controller.startChat(user)
      } catch (e: Exception) {
        Log.e(TAG, "SetupCommit: cannot start the chat: ${e.javaClass.simpleName}")
        return false
      }
    }
    // A profile left by an interrupted earlier attempt gets the name chosen now
    if (!created && user.profile.displayName != name) {
      val updated = controller.apiUpdateProfile(null, user.profile.toProfile().copy(displayName = name)) ?: return false
      chatModel.currentUser.value = user.copy(profile = user.profile.copy(displayName = updated.first.displayName))
    }
    return true
  }

  private fun deleteActivation(context: Context): Boolean =
    try {
      val deleted = Activation.store(context).clear()
      Activation.cipher(context).deleteKey()
      deleted
    } catch (e: Exception) {
      Log.e(TAG, "SetupCommit: cannot delete the activation record: ${e.javaClass.simpleName}")
      false
    }

  private fun completeOnboarding() {
    val appPrefs = ChatController.appPrefs
    if (appPrefs.onboardingStage.get() != OnboardingStage.OnboardingComplete) {
      setLastVersionDefault(chatModel)
      appPrefs.onboardingStage.set(OnboardingStage.OnboardingComplete)
    }
  }
}
