package chat.simplex.common.simplego.desktop

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*

class OwnerOnlyFilesTest {
  private fun mode(p: Path): String = PosixFilePermissions.toString(Files.getPosixFilePermissions(p, LinkOption.NOFOLLOW_LINKS))

  private fun set(p: Path, mode: String) = Files.setPosixFilePermissions(p, PosixFilePermissions.fromString(mode))

  @Test
  fun narrowsFoldersAndFilesBelowTheRootsAndNothingOutside() {
    if (!OwnerOnlyFiles.posix) return // Windows: no POSIX permissions, nothing to narrow
    val base = Files.createTempDirectory("owner-only")
    try {
      val root = Files.createDirectory(base.resolve("data"))
      val sub = Files.createDirectory(root.resolve("simplex_v1_files"))
      val db = Files.createFile(root.resolve("simplex_v1_chat.db"))
      val received = Files.createFile(sub.resolve("photo.jpg"))
      val own = Files.createFile(root.resolve("activation.json"))
      val outside = Files.createFile(base.resolve("outside.txt"))
      val link = Files.createSymbolicLink(root.resolve("link"), outside)
      set(root, "rwxr-xr-x"); set(sub, "rwxrwxr-x"); set(db, "rw-r--r--"); set(received, "rw-rw-rw-")
      set(own, "rw-------"); set(outside, "rw-r--r--")

      val changed = OwnerOnlyFiles.narrow(listOf(root.toFile(), base.resolve("missing").toFile()))

      assertEquals(4, changed)
      assertEquals("rwx------", mode(root))
      assertEquals("rwx------", mode(sub))
      assertEquals("rw-------", mode(db))
      assertEquals("rw-------", mode(received))
      assertEquals("rw-------", mode(own))
      assertEquals("rw-r--r--", mode(outside), "a symbolic link is not followed")
      assertTrue(Files.isSymbolicLink(link))
      assertEquals(0, OwnerOnlyFiles.narrow(listOf(root.toFile())), "a second run changes nothing")
    } finally {
      base.toFile().walkBottomUp().forEach { it.delete() }
    }
  }

  @Test
  fun filesAndFoldersAreOwnerOnlyFromTheStartUnderTheUmask() {
    if (!OwnerOnlyFiles.posix) {
      assertFalse(OwnerOnlyFiles.restrictProcessUmask())
      return
    }
    assertTrue(OwnerOnlyFiles.restrictProcessUmask())
    val dir = Files.createTempDirectory("owner-only")
    try {
      val folder = dir.resolve("made-by-mkdirs").toFile().also { it.mkdirs() }.toPath()
      val file = dir.resolve("written").toFile().also { it.writeText("x") }.toPath()
      assertEquals("rwx------", mode(folder))
      assertEquals("rw-------", mode(file))
    } finally {
      dir.toFile().walkBottomUp().forEach { it.delete() }
    }
  }

  @Test
  fun ownerPermissionsAreKept() {
    if (!OwnerOnlyFiles.posix) return
    val dir = Files.createTempDirectory("owner-only")
    try {
      val readOnly = Files.createFile(dir.resolve("read-only"))
      set(readOnly, "r--r--r--")
      OwnerOnlyFiles.narrow(listOf(dir.toFile()))
      assertEquals("r--------", mode(readOnly))
    } finally {
      dir.toFile().walkBottomUp().forEach { it.delete() }
    }
  }
}
