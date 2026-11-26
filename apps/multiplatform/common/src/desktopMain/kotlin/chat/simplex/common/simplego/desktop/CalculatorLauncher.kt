package chat.simplex.common.simplego.desktop

import chat.simplex.common.platform.DesktopPlatform
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.desktopPlatform
import java.io.File

/**
 * The menu's entry while the disguise is on (section 3): a user-level desktop entry with the system
 * entry's file name, so the menu shows a calculator with the calculator's icon; the same `Exec` and
 * `StartupWMClass` (the shell's window rules need `simplego-messenger`). Switching off removes it.
 */
object CalculatorLauncher {
  const val FILE_NAME = "simplego-messenger.desktop"
  const val ICON_NAME = "simplego-messenger-calculator.png"
  const val WM_CLASS = "simplego-messenger"
  const val MARK = "X-Calculator-Entry=user"
  private val linux get() = desktopPlatform == DesktopPlatform.LINUX_X86_64 || desktopPlatform == DesktopPlatform.LINUX_AARCH64

  private val dataHome: File
    get() = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }?.let(::File) ?: File(System.getProperty("user.home"), ".local/share")

  val entryFile: File get() = File(dataHome, "applications/$FILE_NAME")
  val iconFile: File get() = File(dataHome, "icons/hicolor/192x192/apps/$ICON_NAME")

  fun follow(on: Boolean) {
    if (!linux) return
    try {
      if (on) write() else remove()
    } catch (e: Exception) {
      Log.e(TAG, "Calculator launcher: ${e.javaClass.simpleName}")
    }
  }

  private fun systemEntry(): String? {
    val dirs = (System.getenv("XDG_DATA_DIRS")?.takeIf { it.isNotBlank() } ?: "/usr/local/share:/usr/share").split(':')
    return dirs.map { File(it, "applications/$FILE_NAME") }.firstOrNull { it.isFile }?.readText()
  }

  private fun write() {
    val exec = execOf(systemEntry()) ?: ProcessHandle.current().info().command().orElse(null)?.let { "$it %u" } ?: return
    if (!iconFile.isFile || !iconFile.readBytes().contentEquals(CalculatorIcon.bytes())) {
      iconFile.parentFile.mkdirs()
      iconFile.writeBytes(CalculatorIcon.bytes())
    }
    val text = entry(exec, iconFile.absolutePath)
    if (entryFile.isFile && entryFile.readText() == text) return
    entryFile.parentFile.mkdirs()
    entryFile.writeText(text)
  }

  private fun remove() {
    // only our own entry: a desktop entry the user wrote is never touched
    if (entryFile.isFile && entryFile.readText().contains(MARK)) entryFile.delete()
    if (iconFile.isFile) iconFile.delete()
  }

  /** The `Exec` line of a desktop entry, or null. */
  fun execOf(entry: String?): String? = entry?.lineSequence()?.map { it.trim() }?.firstOrNull { it.startsWith("Exec=") }?.removePrefix("Exec=")?.takeIf { it.isNotBlank() }

  fun entry(exec: String, icon: String): String = buildString {
    append("[Desktop Entry]\n")
    append("Type=Application\n")
    append("Name=Calculator\n")
    append("Name[de]=Rechner\n")
    append("Exec=").append(exec).append('\n')
    append("Icon=").append(icon).append('\n')
    append("Categories=Utility;Calculator;\n")
    append("StartupWMClass=").append(WM_CLASS).append('\n')
    append(MARK).append('\n')
  }
}
