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

  private val P = VaultKind.PHOTO
  private val N = VaultKind.NOTE
  private val F = VaultKind.FILE

  /** The folders of vault-desktop-v2.dc.html: Travel and Server room (photos), Work and Private (notes), Contracts with Clients and Invoices (files). */
  private fun designTree(): VaultFolderTree {
    var t = VaultFolderTree()
    t = t.create("Travel", P, null, 1, "p-travel", 1)!!
    t = t.create("Server room", P, null, 1, "p-server", 2)!!
    t = t.create("Work", N, null, 1, "n-work", 3)!!
    t = t.create("Private", N, null, 1, "n-private", 4)!!
    t = t.create("Contracts", F, null, 1, "f-contracts", 5)!!
    t = t.create("Clients", F, "f-contracts", 1, "f-clients", 6)!!
    t = t.create("Invoices", F, null, 1, "f-invoices", 7)!!
    return t
  }

  // The folder tree

  @Test
  fun everyFolderBelongsToOneKindAndNestsWithoutLimitInIt() {
    var t = designTree()
    assertEquals(listOf("Travel", "Server room"), t.children(null, 1, P).map { it.name })
    assertEquals(listOf("Work", "Private"), t.children(null, 1, N).map { it.name })
    assertEquals(listOf("Contracts", "Invoices"), t.children(null, 1, F).map { it.name })
    assertEquals(listOf("Clients"), t.children("f-contracts").map { it.name })
    // no folder without a kind
    assertTrue(t.folders.all { it.kind != null })
    // deeper and deeper, always in the parent's kind
    var parent = "f-clients"
    for (i in 0 until 20) {
      t = t.create("Level $i", F, parent, 1, "d$i", 10L + i)!!
      parent = "d$i"
    }
    assertEquals(listOf("Contracts", "Clients") + (0 until 20).map { "Level $it" }, t.path("d19").map { it.name })
    assertEquals(F, t.folder("d19")!!.kind)
    // a subfolder of another kind than its parent is refused
    assertNull(t.create("Holiday", P, "f-contracts", 1, "x", 0))
    assertNull(t.create("Ideas", N, "p-travel", 1, "x", 0))
    // the top level is per private notes; a subfolder belongs to its parent's
    assertTrue(t.children(null, 2, F).isEmpty())
    assertEquals(1, t.folder("d19")!!.noteFolderId)
    // no empty names, no unknown parent, no second id
    assertNull(t.create("   ", N, null, 1, "x", 0))
    assertNull(t.create("A", N, "nope", 1, "x", 0))
    assertNull(t.create("A", N, null, 1, "n-work", 0))
    assertEquals("New", t.create("  New  ", N, null, 1, "n", 0)!!.folder("n")!!.name)
  }

  @Test
  fun anItemGoesOnlyIntoAFolderOfItsKindAndMoves() {
    var t = designTree()
    t = t.assign(10, "n-work", N)!!.assign(11, "n-work", N)!!.assign(12, "f-clients", F)!!
    assertEquals(setOf(10L, 11L), t.itemsIn("n-work"))
    // a photo never goes into a notes folder, a note never into a files folder
    assertNull(t.assign(20, "n-work", P))
    assertNull(t.assign(10, "f-contracts", N))
    t = t.assign(10, "n-private", N)!!
    assertEquals(setOf(11L), t.itemsIn("n-work"))
    assertEquals("n-private", t.folderOf(10))
    t = t.unassign(10)
    assertNull(t.folderOf(10))
    // an unknown folder is refused
    assertNull(t.assign(11, "nope", N))
    // the count: the items of the branch
    assertEquals(1, t.count("f-contracts"))
    assertEquals(setOf(12L), t.itemsInBranch("f-contracts"))
    assertEquals(emptySet(), t.itemsIn("f-contracts"))
    assertEquals(1, t.count("n-work"))
  }

  @Test
  fun deletingAFolderMovesItsItemsBackToTheTop() {
    var t = designTree().assign(10, "f-contracts", F)!!.assign(11, "f-clients", F)!!.assign(13, "n-work", N)!!
    t = t.delete("f-contracts")
    assertEquals(listOf("Invoices"), t.children(null, 1, F).map { it.name })
    assertNull(t.folder("f-clients"))
    assertNull(t.folderOf(10))
    assertNull(t.folderOf(11))
    assertEquals("n-work", t.folderOf(13))
  }

  @Test
  fun aDeletedNoteLeavesItsFolder() {
    var t = designTree().assign(10, "n-work", N)!!.assign(11, "n-private", N)!!
    t = t.prune(existing = setOf(11), noteFolderId = 1)
    assertNull(t.folderOf(10))
    assertEquals("n-private", t.folderOf(11))
    // the items of other private notes are not touched
    var other = t.create("Other", N, null, 2, "o1", 9)!!.assign(50, "o1", N)!!
    other = other.prune(existing = setOf(11), noteFolderId = 1)
    assertEquals("o1", other.folderOf(50))
  }

  // The migration of version 1

  /** A version 1 tree, folders without kind: Projects (mixed) with Laptop (photos) and Empty; Documents (files); Ideas (empty). */
  private fun version1(): VaultFolderTree = VaultFolderTree(
    listOf(
      VaultFolder("pr", "Projects", null, 1, 1),
      VaultFolder("la", "Laptop", "pr", 1, 2),
      VaultFolder("em", "Empty", "pr", 1, 3),
      VaultFolder("do", "Documents", null, 1, 4),
      VaultFolder("id", "Ideas", null, 1, 5),
      VaultFolder("ot", "Other profile", null, 2, 6),
    ),
    mapOf(1L to "pr", 2L to "pr", 3L to "pr", 4L to "la", 5L to "do", 6L to "do", 7L to "pr", 50L to "ot")
  )

  private val kinds = mapOf(1L to N, 2L to P, 3L to F, 4L to P, 5L to F, 6L to F, 50L to N)

  @Test
  fun theMigrationGivesEveryFolderAKindAndSplitsAMixedFolder() {
    val old = version1()
    assertTrue(old.needsMigration(1))
    val t = old.migrate(1) { kinds[it] }
    assertFalse(t.needsMigration(1))
    // the mixed folder Projects: one folder per kind with the same name; it is needed in photos
    // (its photo and the photos of Laptop), notes (its note and the empty Empty) and files (its file)
    val projects = t.folders.filter { it.name == "Projects" }
    assertEquals(listOf(P to "pr", N to "pr-notes", F to "pr-files"), projects.map { it.kind to it.id })
    assertTrue(projects.all { it.parent == null && it.noteFolderId == 1L })
    assertEquals(setOf(2L), t.itemsIn("pr"))
    assertEquals(setOf(1L), t.itemsIn("pr-notes"))
    assertEquals(setOf(3L), t.itemsIn("pr-files"))
    // a folder of one kind goes to that kind, below the copy of its parent of the same kind
    assertEquals(VaultFolder("la", "Laptop", "pr", 1, 2, P), t.folder("la"))
    assertEquals(setOf(4L), t.itemsIn("la"))
    assertEquals(VaultFolder("do", "Documents", null, 1, 4, F), t.folder("do"))
    assertEquals(setOf(5L, 6L), t.itemsIn("do"))
    // an empty folder goes to Notes; the notes copy of its parent holds it
    assertEquals(VaultFolder("em", "Empty", "pr-notes", 1, 3, N), t.folder("em"))
    assertEquals(VaultFolder("id", "Ideas", null, 1, 5, N), t.folder("id"))
    // an item whose kind is not known any more (deleted) loses its folder
    assertNull(t.folderOf(7))
    // the folders of another profile wait for their own private notes
    assertNull(t.folder("ot")!!.kind)
    assertEquals("ot", t.folderOf(50))
    assertTrue(t.needsMigration(2))
    val both = t.migrate(2) { kinds[it] }
    assertEquals(N, both.folder("ot")!!.kind)
    // every item is in a folder of its own kind
    for ((item, folder) in both.items) assertEquals(kinds[item], both.folder(folder)!!.kind, "item $item")
    // a migrated tree stays as it is
    assertEquals(both, both.migrate(1) { kinds[it] })
  }

  @Test
  fun aVersion1FileIsReadAndWrittenAsVersion2() {
    val store = VaultFolderStore(dir, key("database passphrase"))
    store.write(version1(), version = 1)
    val v1 = Json.parseToJsonElement(store.file.readText()).jsonObject
    assertEquals(1, v1["version"]!!.jsonPrimitive.content.toInt())
    val read = store.read()
    assertEquals(1, store.readVersion)
    assertEquals(version1(), read)
    assertTrue(read.folders.all { it.kind == null })
    store.write(read.migrate(1) { kinds[it] })
    val v2 = Json.parseToJsonElement(store.file.readText()).jsonObject
    assertEquals(2, v2["version"]!!.jsonPrimitive.content.toInt())
    // the same data key, its wrap unchanged; still encrypted and owner only
    assertEquals(v1["keys"], v2["keys"])
    for (word in listOf("Projects", "Laptop", "photos", "notes")) assertFalse(word in store.file.readText(), word)
    if ("posix" in FileSystems.getDefault().supportedFileAttributeViews()) {
      assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), Files.getPosixFilePermissions(store.file.toPath()))
    }
    val again = store.read()
    assertEquals(2, store.readVersion)
    assertEquals(P, again.folder("pr")!!.kind)
    assertEquals(N, again.folder("pr-notes")!!.kind)
    assertEquals(read.migrate(1) { kinds[it] }, again)
  }

  // The folder file

  @Test
  fun theStoreKeepsTheTreeEncryptedAndOwnerOnly() {
    val store = VaultFolderStore(dir, key("database passphrase"))
    assertEquals(VaultFolderTree(), store.read())
    val tree = designTree().assign(10, "n-work", N)!!.assign(12, "f-clients", F)!!
    store.write(tree)
    assertEquals(tree, store.read())
    // nothing of the content is readable in the file
    val text = store.file.readText()
    // the folder names; a two-letter id like "f2" can occur in base64 by chance and is not checked
    for (word in listOf("Travel", "Server room", "Work", "Private", "Contracts", "Clients", "Invoices", "photos", "files")) assertFalse(word in text, word)
    val json = Json.parseToJsonElement(text).jsonObject
    assertEquals("simplego-vault-folders", json["format"]!!.jsonPrimitive.content)
    assertEquals(2, json["version"]!!.jsonPrimitive.content.toInt())
    assertEquals("db-key", json["keys"]!!.jsonArray.single().jsonObject["kind"]!!.jsonPrimitive.content)
    if ("posix" in FileSystems.getDefault().supportedFileAttributeViews()) {
      assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), Files.getPosixFilePermissions(store.file.toPath()))
    }
    // no temporary file is left
    assertEquals(listOf(VaultFolderStore.FILE_NAME), dir.list()!!.toList())
  }

  @Test
  fun aNewDatabasePassphraseWrapsTheDataKeyAnew() {
    val tree = designTree().assign(10, "n-work", N)!!
    VaultFolderStore(dir, key("old passphrase")).write(tree)
    val before = Json.parseToJsonElement(VaultFolderStore(dir, key("old passphrase")).file.readText()).jsonObject
    // the database key changed (Settings > Database passphrase): the folders open with the new key, not with the old one
    VaultFolderStore(dir, key("new passphrase")).rewrap("old passphrase".toByteArray(), "new passphrase".toByteArray())
    assertEquals(tree, VaultFolderStore(dir, key("new passphrase")).read())
    assertEquals(VaultFolderStoreException.Reason.LOCKED, assertFailsWith<VaultFolderStoreException> { VaultFolderStore(dir, key("old passphrase")).read() }.reason)
    // the content is the same, only the wrap of the data key changed
    val after = Json.parseToJsonElement(VaultFolderStore(dir, key("new passphrase")).file.readText()).jsonObject
    assertEquals(before["data"], after["data"])
    assertEquals(before["nonce"], after["nonce"])
    assertNotEquals(before["keys"], after["keys"])
    // a wrong old key changes nothing
    val bytes = VaultFolderStore(dir, key("new passphrase")).file.readBytes()
    assertFailsWith<VaultFolderStoreException> { VaultFolderStore(dir, key("x")).rewrap("wrong".toByteArray(), "x".toByteArray()) }
    assertContentEquals(bytes, VaultFolderStore(dir, key("new passphrase")).file.readBytes())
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
