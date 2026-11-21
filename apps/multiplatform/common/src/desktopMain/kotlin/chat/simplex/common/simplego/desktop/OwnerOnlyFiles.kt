package chat.simplex.common.simplego.desktop

import com.sun.jna.NativeLibrary
import com.sun.jna.Platform
import java.io.File
import java.io.IOException
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission

/**
 * SimpleGo: the app's config, data and temporary folders belong to its user alone (decision D5).
 *
 * - [restrictProcessUmask] sets the process umask to 077 before anything is written, so every
 *   folder and file this process creates is owner-only from the start: rwx------ for folders,
 *   rw------- for files. It covers the Haskell core in the same process too (databases and their
 *   journals, received files) and the shared code (settings.properties and its temporary file,
 *   themes.yaml). It also applies to files the user saves outside these folders.
 * - [narrow] corrects an existing install once at start: every folder and file below the given
 *   folders that grants anything to group or others loses those permissions; the owner's are
 *   kept. Symbolic links are neither followed nor changed, so nothing outside is touched.
 *
 * Both do nothing on a file system without POSIX permissions.
 */
object OwnerOnlyFiles {
  const val OWNER_ONLY_UMASK = 0b000_111_111 // 077

  private val GROUP_AND_OTHERS: Set<PosixFilePermission> = setOf(
    PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_WRITE, PosixFilePermission.GROUP_EXECUTE,
    PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_WRITE, PosixFilePermission.OTHERS_EXECUTE,
  )

  val posix: Boolean get() = "posix" in FileSystems.getDefault().supportedFileAttributeViews()

  /** True when the umask is 077 afterwards. */
  fun restrictProcessUmask(): Boolean {
    if (!posix || Platform.isWindows()) return false
    return try {
      val umask = NativeLibrary.getInstance(Platform.C_LIBRARY_NAME).getFunction("umask")
      umask.invokeInt(arrayOf(OWNER_ONLY_UMASK))
      // umask returns the previous mask: setting it again reads back what the first call set
      umask.invokeInt(arrayOf(OWNER_ONLY_UMASK)) == OWNER_ONLY_UMASK
    } catch (e: Throwable) {
      false
    }
  }

  /** Narrows [roots] and everything below them. Returns the number of entries changed. */
  fun narrow(roots: List<File>): Int {
    if (!posix) return 0
    var changed = 0
    roots.forEach { root ->
      val start = root.toPath()
      if (!Files.isDirectory(start, LinkOption.NOFOLLOW_LINKS)) return@forEach
      Files.walkFileTree(start, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
          if (narrowOne(dir)) changed++
          return FileVisitResult.CONTINUE
        }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
          if (!attrs.isSymbolicLink && narrowOne(file)) changed++
          return FileVisitResult.CONTINUE
        }

        // A file that vanished or cannot be read is left as it is; the walk goes on
        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = FileVisitResult.CONTINUE
      })
    }
    return changed
  }

  private fun narrowOne(path: Path): Boolean {
    val view = Files.getFileAttributeView(path, PosixFileAttributeView::class.java, LinkOption.NOFOLLOW_LINKS) ?: return false
    return try {
      val permissions = view.readAttributes().permissions()
      if (permissions.none { it in GROUP_AND_OTHERS }) return false
      view.setPermissions(permissions - GROUP_AND_OTHERS)
      true
    } catch (e: IOException) {
      false
    }
  }
}
