package chat.simplex.common.platform

import java.awt.Toolkit

// SENTINEL X: the compositor and the shell identify our window by its X11 WM_CLASS, which XWayland
// reports to a Wayland compositor as the app_id. AWT derives it from the main class, which makes it
// chat-simplex-desktop-MainKt, so it is replaced by the app id here.
// AWT has no public API for it. sun.awt.X11.XToolkit keeps the name in the private static field
// awtAppClassName, assigns it in its constructor from the bottom frame of the stack, and reads it
// when a window is created. So the toolkit has to exist before the field can be set, and the field
// has to be set before the first window is created. The distribution opens the package for this
// (--add-opens in desktop/build.gradle.kts); without it the field stays as AWT set it.
// Any failure only logs, and the app then starts with the name AWT derived.
const val APP_WM_CLASS = "sentinelx-messenger"
private const val AWT_APP_CLASS_NAME = "awtAppClassName"

fun setAppWmClass() {
  if (!desktopPlatform.isLinux()) return
  try {
    val toolkit = Toolkit.getDefaultToolkit()
    val field = toolkit.javaClass.getDeclaredField(AWT_APP_CLASS_NAME)
    field.isAccessible = true
    // a static field, so the instance is only passed to satisfy Field.set
    field.set(toolkit, APP_WM_CLASS)
    val stored = field.get(toolkit)
    if (stored != APP_WM_CLASS) {
      Log.w(TAG, "WM_CLASS: the toolkit kept $stored")
    }
  } catch (e: Throwable) {
    Log.w(TAG, "WM_CLASS: cannot set $APP_WM_CLASS: ${e.message}")
  }
}
