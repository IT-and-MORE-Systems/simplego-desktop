package chat.simplex.common.platform

import java.io.File
import java.util.*

private val home = System.getProperty("user.home")
// SENTINEL X: our own folder name for settings, data and temporary files (tmpDir in
// Files.desktop.kt), so the app never reads or writes the folders of an upstream SimpleX
// install or of an earlier sentinelx-messenger test build on the same machine. There is no
// migration from those folders.
internal const val APP_DIR_NAME = "simplego-messenger"
private val unixConfigPath = (System.getenv("XDG_CONFIG_HOME") ?: "$home/.config") + "/" + APP_DIR_NAME
internal val unixDataHome = System.getenv("XDG_DATA_HOME") ?: "$home/.local/share"
private val unixDataPath = "$unixDataHome/$APP_DIR_NAME"
// SENTINEL X: where a preinstalled laptop finds its activation file; read from Desktop 08 on.
internal const val PREINSTALLED_ACTIVATION_PATH = "/etc/simplego/activation/messenger.sxact"
// DesktopPlatform's constants read this file's paths, so an eager value is null when the enum initializes first.
val desktopPlatform by lazy { detectDesktopPlatform() }

enum class DesktopPlatform(val libExtension: String, val configPath: String, val dataPath: String) {
  LINUX_X86_64("so", unixConfigPath, unixDataPath),
  LINUX_AARCH64("so", unixConfigPath, unixDataPath),
  WINDOWS_X86_64("dll", System.getenv("AppData") + File.separator + "SimpleX", System.getenv("AppData") + File.separator + "SimpleX"),
  MAC_X86_64("dylib", unixConfigPath, unixDataPath),
  MAC_AARCH64("dylib", unixConfigPath, unixDataPath);

  fun isLinux() = this == LINUX_X86_64 || this == LINUX_AARCH64
  fun isWindows() = this == WINDOWS_X86_64
  fun isMac() = this == MAC_X86_64 || this == MAC_AARCH64
}

private fun detectDesktopPlatform(): DesktopPlatform {
  val os = System.getProperty("os.name", "generic").lowercase(Locale.ENGLISH)
  val arch = System.getProperty("os.arch")
  return when {
    os == "linux" && (arch.contains("x86") || arch == "amd64") -> DesktopPlatform.LINUX_X86_64
    os == "linux" && arch == "aarch64" -> DesktopPlatform.LINUX_AARCH64
    os.contains("windows") && (arch.contains("x86") || arch == "amd64") -> DesktopPlatform.WINDOWS_X86_64
    os.contains("mac") && arch.contains("x86") -> DesktopPlatform.MAC_X86_64
    os.contains("mac") && arch.contains("aarch64") -> DesktopPlatform.MAC_AARCH64
    else -> TODO("Currently, your processor's architecture ($arch) or os ($os) are unsupported. Please, contact us")
  }
}
