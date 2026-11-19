package chat.simplex.common.platform

import java.awt.Toolkit

// SENTINEL X: AWT on X11 assumes that the window manager puts each frame into a frame window of its own
// (reparenting) and, until the frame arrives, sizes the content with guessed insets (top 25, left, bottom and
// right 5). The X11 window manager of a wlroots compositor such as labwc, built into wlroots for XWayland and
// announcing itself as "wlroots wm", never reparents, so the guess stays: the content is drawn smaller than the
// window and leaves strips at the right and at the bottom.
// AWT only knows Compiz, Looking Glass and CWM as non-reparenting, or takes the environment variable
// _JAVA_AWT_WM_NONREPARENTING. sun.awt.X11.XWM caches the answer in the private static field
// awtWMNonReparenting (-1 until the first window asks), so setting it to 1 before the first window exists has the
// effect of the variable. The name is read from AWT's own _NET_SUPPORTING_WM_CHECK detection, which the toolkit
// runs when it is created. Any other window manager, and a user who set the variable, keep AWT's behaviour.
// This needs the same --add-opens as setAppWmClass(); any failure only logs and the app starts as before.
private const val NON_REPARENTING_ENV = "_JAVA_AWT_WM_NONREPARENTING"
private const val WLROOTS_X11_WM_NAME = "wlroots wm"

fun markWlrootsWmNonReparenting() {
  if (!desktopPlatform.isLinux() || System.getenv(NON_REPARENTING_ENV) != null) return
  try {
    val toolkit = Toolkit.getDefaultToolkit()
    if (toolkit.javaClass.name != "sun.awt.X11.XToolkit") return
    val xwm = Class.forName("sun.awt.X11.XWM")
    val netProtocol = xwm.getDeclaredField("g_net_protocol").apply { isAccessible = true }.get(null) ?: return
    val wmName = netProtocol.javaClass.getDeclaredMethod("getWMName").apply { isAccessible = true }.invoke(netProtocol)
    if (wmName != WLROOTS_X11_WM_NAME) return
    val nonReparenting = xwm.getDeclaredField("awtWMNonReparenting").apply { isAccessible = true }
    nonReparenting.setInt(null, 1)
    Log.i(TAG, "window manager \"$wmName\" does not reparent, AWT told so")
  } catch (e: Throwable) {
    Log.w(TAG, "non-reparenting window manager: cannot tell AWT: ${e.message}")
  }
}
