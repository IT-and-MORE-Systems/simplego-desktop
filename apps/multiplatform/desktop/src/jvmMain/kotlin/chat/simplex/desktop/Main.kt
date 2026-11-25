package chat.simplex.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import chat.simplex.common.acquireSingleInstance
import chat.simplex.common.installOpenUriHandler
import chat.simplex.common.linkFromArgs
import chat.simplex.common.platform.*
import chat.simplex.common.platform.DesktopPlatform
import chat.simplex.common.showApp
import chat.simplex.common.simplego.desktop.DesktopActivationKeys
import chat.simplex.common.simplego.desktop.OwnerOnlyFiles
import chat.simplex.common.simplego.desktop.SimpleGoBuild
import chat.simplex.common.singleInstanceLock
import chat.simplex.common.startShowFileWatcher
import chat.simplex.common.views.helpers.*
import kotlinx.coroutines.*
import java.io.File

fun main(args: Array<String>) {
  // SimpleGo: owner-only folders and files from the first write on, then an earlier install corrected once
  if (!OwnerOnlyFiles.restrictProcessUmask() && OwnerOnlyFiles.posix) Log.e(TAG, "OwnerOnlyFiles: umask not set")
  OwnerOnlyFiles.narrow(listOf(File(desktopPlatform.configPath), dataDir, tmpDir))
  // SimpleGo: the build flag, before anything could ask which activation keys are trusted
  DesktopActivationKeys.configure(ActivationBuildConfig.TRUST_TEST_KEY)
  configureSimpleGoBuild()
  try {
    // SENTINEL X: before anything can create a window, so every window of this process carries
    // our WM_CLASS. It initializes AWT, so it stays inside the try like showApp (see below).
    setAppWmClass()
    markWlrootsWmNonReparenting()
    val link = linkFromArgs(args)
    if (!acquireSingleInstance(link)) return
    link?.let { chatModel.appOpenUrl.value = null to it }
    // started after the launch link is stored, so a link it forwards later is not overwritten
    if (singleInstanceLock) startShowFileWatcher()
    // Clean shared temp dirs only in the owning instance (not in a Files.desktop val
    // initializer, which a transient second instance would also run). Early: before settings writes.
    preferencesTmpDir.deleteRecursively()
    // Disable hardware acceleration
    //System.setProperty("skiko.renderApi", "SOFTWARE")
    initHaskell()
    runMigrations()
    initApp()
    registerLinkSchemes()
    tmpDir.deleteRecursively()
    tmpDir.mkdir()
    // Only the owning instance cleans tmpDir on exit (see preferencesTmpDir above).
    tmpDir.deleteOnExit()
    // installOpenUriHandler and showApp stay inside the try: whichever touches AWT first makes the process's
    // first AWT init, a known startup failure cause (#4146); later crashes go to showApp's WindowExceptionHandler.
    if (desktopPlatform.isMac()) installOpenUriHandler()
    return showApp()
  } catch (e: Throwable) {
    showStartupError(e) // the jpackage launcher otherwise hides the error behind "Failed to launch JVM" (#4146)
    throw e
  }
}

// SimpleGo: the version and the commit of the build, from the generated build config (Briefing Desktop 14)
internal fun configureSimpleGoBuild() =
  SimpleGoBuild.configure(ActivationBuildConfig.VERSION, ActivationBuildConfig.STAGE, ActivationBuildConfig.BUILD_COMMIT)

@OptIn(ExperimentalComposeUiApi::class)
@Suppress("UnsafeDynamicallyLoadedCode")
private fun initHaskell() {
  val resourcesDir = File(System.getProperty("compose.application.resources.dir"))
  val vlcDir = File(resourcesDir.absolutePath + File.separator + "vlc")
  if (desktopPlatform == DesktopPlatform.WINDOWS_X86_64) {
    windowsLoadRequiredLibs(resourcesDir, vlcDir)
  } else {
    System.load(File(resourcesDir, "libapp-lib.${desktopPlatform.libExtension}").absolutePath)
  }
  // No picture without preloading it, only sound. However, with libs from AppImage it works without preloading
  //val libXcb = "libvlc_xcb_events.so.0.0.0"
  //System.load(File(File(vlcDir, "vlc"), libXcb).absolutePath)
  System.setProperty("jna.library.path", vlcDir.absolutePath)
  //discoverVlcLibs(File(File(vlcDir, "vlc"), "plugins").absolutePath)
  initHS()

  platform = object: PlatformInterface {}
}

private fun windowsLoadRequiredLibs(libsTmpDir: File, vlcDir: File) {
  val mainLibs = arrayOf(
    "libcrypto-3-x64.dll",
    "libsimplex.dll",
    "libapp-lib.dll"
  )
  mainLibs.forEach {
    System.load(File(libsTmpDir, it).absolutePath)
  }
  val vlcLibs = arrayOf(
    "libvlccore.dll",
    "libvlc.dll",
    "axvlc.dll",
    "npvlc.dll"
  )
  vlcLibs.forEach {
    System.load(File(vlcDir, it).absolutePath)
  }
}
