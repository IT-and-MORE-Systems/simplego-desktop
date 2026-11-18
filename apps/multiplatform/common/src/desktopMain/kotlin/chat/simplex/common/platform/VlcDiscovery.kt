package chat.simplex.common.platform

import uk.co.caprica.vlcj.binding.lib.LibC
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.factory.discovery.strategy.BaseNativeDiscoveryStrategy
import java.io.File

// SENTINEL X: vlcj's default discovery on Linux searches vlcj.config files, jna.library.path and the working directory
// before the system folders, and PATH after them, so a libvlc placed in the working directory or named in a vlcj.config
// would be loaded instead of the system VLC. Here only these folders are tried, one strategy each, in this order:
// - the VLC bundled in the app's install directory (lib/app/resources/vlc), if present. Main.kt puts the same folder
//   on jna.library.path, which JNA searches first, so it has to come first here too;
// - the Debian system location, with the plugins in its vlc/plugins folder.
// MediaPlayerFactory ignores a failed discovery and lets JNA search on its own, so no factory is created then.
private const val SYSTEM_VLC_DIR = "/usr/lib/x86_64-linux-gnu"
private const val PLUGIN_PATH_ENV = "VLC_PLUGIN_PATH"

fun vlcDiscoveryDirectories(): List<String> {
  val resourcesDir = System.getProperty("compose.application.resources.dir")
  val bundledDir = resourcesDir?.let { File(it, "vlc") }?.takeIf { it.isDirectory }?.absolutePath
  return listOfNotNull(bundledDir, SYSTEM_VLC_DIR)
}

fun newVlcFactory(vararg libvlcArgs: String): MediaPlayerFactory {
  if (!desktopPlatform.isLinux()) return MediaPlayerFactory(*libvlcArgs)
  val directories = vlcDiscoveryDirectories()
  val discovery = NativeDiscovery(*directories.map { VlcDirectoryDiscoveryStrategy(it) }.toTypedArray())
  if (!discovery.discover()) throw UnsatisfiedLinkError("VLC not found in ${directories.joinToString()}")
  return MediaPlayerFactory(discovery, *libvlcArgs)
}

private class VlcDirectoryDiscoveryStrategy(private val directory: String): BaseNativeDiscoveryStrategy(
  arrayOf("""libvlc\.so(?:\.\d)*""", """libvlccore\.so(?:\.\d)*"""),
  arrayOf("%s/vlc/plugins")
) {
  override fun supported(): Boolean = desktopPlatform.isLinux()

  override fun discoveryDirectories(): List<String> = listOf(directory)

  // The plugins always come from the found folder, also when VLC_PLUGIN_PATH is already set in the environment
  override fun onFound(path: String): Boolean {
    setPluginPath(String.format("%s/vlc/plugins", path))
    return true
  }

  override fun setPluginPath(pluginPath: String): Boolean = LibC.INSTANCE.setenv(PLUGIN_PATH_ENV, pluginPath, 1) == 0
}
