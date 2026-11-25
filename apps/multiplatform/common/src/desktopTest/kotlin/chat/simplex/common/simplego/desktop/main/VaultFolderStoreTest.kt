package chat.simplex.common.simplego.desktop.main

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import kotlin.test.*

class VaultFolderStoreTest {
  private val dir: File = Files.createTempDirectory("sg-vault-test").toFile()

  @AfterTest
  fun cleanUp() {
    dir.deleteRecursively()
  }

  private fun key(s: String): () -> ByteArray? = { s.toByteArray() }

  /** The folders of the design: Projekte with Kunde Nord and Werkstatt, Privat, Belege. */
  private fun designTree(): VaultFolderTree {
    var t = VaultFolderTree()
    t = t.create("Projekte", null, 1, "f1", 1)!!
    t = t.create("Kunde Nord", "f1", 1, "f2", 2)!!
    t = t.create("Werkstatt", "f1", 1, "f3", 3)!!
    t = t.create("Privat", null, 1, "f4", 4)!!
    t = t.create("Belege", null, 1, "f5", 5)!!
    return t
  }

  // The folder tree

  @Test
  fun foldersAreCreatedAndNestWithoutLimit() {
    var t = designTree()
    assertEquals(listOf("Projekte", "Privat", "Belege"), t.children(null, 1).map { it.name })
    assertEquals(listOf("Kunde Nord", "Werkstatt"), t.children("f1", 1).map { it.name })
    // deeper and deeper
    var parent = "f2"
    for (i in 0 until 20) {
      t = t.create("Ebene $i", parent, 1, "d$i", 10L + i)!!
      parent = "d$i"
    }
    assertEquals(listOf("Projekte", "Kunde Nord") + (0 until 20).map { "Ebene $it" }, t.path("d19").map { it.name })
    // the top level is per private notes; a subfolder belongs to its parent's
    assertTrue(t.children(null, 2).isEmpty())
    assertEquals(1, t.folder("d19")!!.noteFolderId)
    // no empty names, no unknown parent, no second id
    assertNull(t.create("   ", null, 1, "x", 0))
    assertNull(t.create("A", "nope", 1, "x", 0))
    assertNull(t.create("A", null, 1, "f1", 0))
    assertEquals("Neu", t.create("  Neu  ", null, 1, "n", 0)!!.folder("n")!!.name)
  }

  @Test
  fun anItemIsInOneFolderAtMostAndMoves() {
    var t = designTree()
    t = t.assign(10, "f2").assign(11, "f2").assign(12, "f3")
    assertEquals(setOf(10L, 11L), t.itemsIn("f2"))
    t = t.assign(10, "f4")
    assertEquals(setOf(11L), t.itemsIn("f2"))
    assertEquals("f4", t.folderOf(10))
    t = t.assign(10, null)
    assertNull(t.folderOf(10))
    // an unknown folder changes nothing
    assertEquals(t, t.assign(11, "nope"))
    // the count: subfolders and items
    assertEquals(2, t.count("f1"))
    assertEquals(1, t.count("f2"))
  }

  @Test
  fun deletingAFolderMovesItsItemsBackToTheTop() {
    var t = designTree().assign(10, "f1").assign(11, "f2").assign(12, "f3").assign(13, "f4")
    t = t.delete("f1")
    assertEquals(listOf("Privat", "Belege"), t.children(null, 1).map { it.name })
    assertNull(t.folder("f2"))
    assertNull(t.folder("f3"))
    assertNull(t.folderOf(10))
    assertNull(t.folderOf(11))
    assertNull(t.folderOf(12))
    assertEquals("f4", t.folderOf(13))
  }

  @Test
  fun aDeletedNoteLeavesItsFolder() {
    var t = designTree().assign(10, "f2").assign(11, "f4")
    t = t.prune(existing = setOf(11), noteFolderId = 1)
    assertNull(t.folderOf(10))
    assertEquals("f4", t.folderOf(11))
    // the items of other private notes are not touched
    var other = t.create("Fremd", null, 2, "o1", 9)!!.assign(50, "o1")
    other = other.prune(existing = setOf(11), noteFolderId = 1)
    assertEquals("o1", other.folderOf(50))
  }

  // The folder file

  @Test
  fun theStoreKeepsTheTreeEncryptedAndOwnerOnly() {
    val store = VaultFolderStore(dir, key("database passphrase"))
    assertEquals(VaultFolderTree(), store.read())
    val tree = designTree().assign(10, "f2").assign(12, "f3")
    store.write(tree)
    assertEquals(tree, store.read())
    // nothing of the content is readable in the file
    val text = store.file.readText()
    // the folder names; a two-letter id like "f2" can occur in base64 by chance and is not checked
    for (word in listOf("Projekte", "Kunde Nord", "Werkstatt", "Privat", "Belege")) assertFalse(word in text, word)
    val json = Json.parseToJsonElement(text).jsonObject
    assertEquals("simplego-vault-folders", json["format"]!!.jsonPrimitive.content)
    assertEquals(1, json["version"]!!.jsonPrimitive.content.toInt())
    assertEquals("db-key", json["keys"]!!.jsonArray.single().jsonObject["kind"]!!.jsonPrimitive.content)
    if ("posix" in FileSystems.getDefault().supportedFileAttributeViews()) {
      assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), Files.getPosixFilePermissions(store.file.toPath()))
    }
    // no temporary file is left
    assertEquals(listOf(VaultFolderStore.FILE_NAME), dir.list()!!.toList())
  }

  @Test
  fun everyWriteHasAFreshNonceAndKeepsTheKeys() {
    val store = VaultFolderStore(dir, key("k"))
    store.write(designTree())
    val first = Json.parseToJsonElement(store.file.readText()).jsonObject
    store.write(designTree())
    val second = Json.parseToJsonElement(store.file.readText()).jsonObject
    assertNotEquals(first["nonce"], second["nonce"])
    assertNotEquals(first["data"], second["data"])
    // the wrapped data key stays, so a later second wrap (the calculator code) keeps working
    assertEquals(first["keys"], second["keys"])
  }

  @Test
  fun aWrongKeyFailsCleanlyAndNothingIsOverwritten() {
    VaultFolderStore(dir, key("right")).write(designTree())
    val before = VaultFolderStore(dir, key("right")).file.readBytes()
    val wrong = VaultFolderStore(dir, key("wrong"))
    val e = assertFailsWith<VaultFolderStoreException> { wrong.read() }
    assertEquals(VaultFolderStoreException.Reason.LOCKED, e.reason)
    assertFailsWith<VaultFolderStoreException> { wrong.write(VaultFolderTree()) }
    // no key at all
    assertEquals(VaultFolderStoreException.Reason.LOCKED, assertFailsWith<VaultFolderStoreException> { VaultFolderStore(dir, { null }).read() }.reason)
    assertContentEquals(before, wrong.file.readBytes())
    assertEquals(designTree(), VaultFolderStore(dir, key("right")).read())
  }

  @Test
  fun aDamagedFileIsNotReadableAndNotOverwritten() {
    val store = VaultFolderStore(dir, key("k"))
    store.write(designTree())
    val json = Json.parseToJsonElement(store.file.readText()).jsonObject
    val data = json["data"]!!.jsonPrimitive.content
    val flipped = (if (data[0] == 'A') "B" else "A") + data.substring(1)
    store.file.writeText(JsonObject(json + ("data" to kotlinx.serialization.json.JsonPrimitive(flipped))).toString())
    assertEquals(VaultFolderStoreException.Reason.UNREADABLE, assertFailsWith<VaultFolderStoreException> { store.read() }.reason)
    store.file.writeText("not json")
    assertEquals(VaultFolderStoreException.Reason.UNREADABLE, assertFailsWith<VaultFolderStoreException> { store.read() }.reason)
    assertFailsWith<VaultFolderStoreException> { store.write(designTree()) }
    assertEquals("not json", store.file.readText())
  }
}
