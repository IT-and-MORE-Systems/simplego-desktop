package chat.simplex.common.simplego.desktop.main

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A folder of the vault. It belongs to one [kind] (photos, notes or files, Briefing Desktop 15) and
 * nests without limit inside it; [parent] null is the kind's top level in the private notes
 * [noteFolderId]. [kind] is null only for a folder of a version 1 file whose private notes have not
 * been opened since (another profile's): it is migrated when they open ([VaultFolderTree.migrate]).
 */
data class VaultFolder(val id: String, val name: String, val parent: String?, val noteFolderId: Long, val createdAt: Long, val kind: VaultKind? = null)

/**
 * SimpleGo: the folders of the vault (Briefing Desktop 12, 15). The core has no folders, so the tree
 * and the assignment of the private notes' items (by item id) to the folders are kept by the desktop.
 * An item belongs to at most one folder, and only to a folder of its own kind; an item without a
 * folder is at its kind's top level. Immutable: every change returns a new tree.
 */
class VaultFolderTree(val folders: List<VaultFolder> = emptyList(), val items: Map<Long, String> = emptyMap()) {
  private val byId: Map<String, VaultFolder> = folders.associateBy { it.id }

  fun folder(id: String?): VaultFolder? = id?.let { byId[it] }

  /** The folders directly in [parent] (null: the top level of [kind] in [noteFolderId]), in the order they were created. */
  fun children(parent: String?, noteFolderId: Long, kind: VaultKind): List<VaultFolder> =
    folders.filter { it.parent == parent && it.kind == kind && (parent != null || it.noteFolderId == noteFolderId) }

  /** The folders directly in [parent]; they are of the parent's kind. */
  fun children(parent: String): List<VaultFolder> = folders.filter { it.parent == parent }

  /** The items directly in [folderId]. */
  fun itemsIn(folderId: String): Set<Long> = items.filterValues { it == folderId }.keys

  /** The items in [folderId] and in every folder below it. */
  fun itemsInBranch(folderId: String): Set<Long> {
    val branch = withDescendants(folderId)
    return items.filterValues { it in branch }.keys
  }

  fun folderOf(itemId: Long): String? = items[itemId]

  /** What a folder shows as its count: the items in its branch (vault-desktop-v2.dc.html). */
  fun count(folderId: String): Int = itemsInBranch(folderId).size

  /** The chain from the top level down to [folderId]. */
  fun path(folderId: String?): List<VaultFolder> {
    val out = ArrayList<VaultFolder>()
    var f = folder(folderId)
    while (f != null && f !in out) {
      out.add(0, f)
      f = folder(f.parent)
    }
    return out
  }

  /** [folderId] and every folder below it, without limit. */
  fun withDescendants(folderId: String): Set<String> {
    val out = LinkedHashSet<String>()
    val queue = ArrayDeque(listOf(folderId))
    while (queue.isNotEmpty()) {
      val id = queue.removeFirst()
      if (!out.add(id)) continue
      folders.filter { it.parent == id }.forEach { queue.add(it.id) }
    }
    return out
  }

  /**
   * A new folder named [name] (trimmed, not empty) of [kind] in [parent] (null: the kind's top level);
   * null when the name is empty, the id is taken, or the parent does not exist or is of another kind.
   */
  fun create(name: String, kind: VaultKind, parent: String?, noteFolderId: Long, id: String, now: Long): VaultFolderTree? {
    val n = name.trim()
    if (n.isEmpty() || byId.containsKey(id)) return null
    val p = if (parent != null) byId[parent] ?: return null else null
    if (p != null && p.kind != kind) return null
    val nf = p?.noteFolderId ?: noteFolderId
    return VaultFolderTree(folders + VaultFolder(id, n, parent, nf, now, kind), items)
  }

  /** [itemId] of [kind] moved into [folderId]; null when the folder does not exist or is of another kind. */
  fun assign(itemId: Long, folderId: String, kind: VaultKind): VaultFolderTree? {
    val f = byId[folderId] ?: return null
    if (f.kind != kind) return null
    return VaultFolderTree(folders, items + (itemId to folderId))
  }

  /** [itemId] back to its kind's top level. */
  fun unassign(itemId: Long): VaultFolderTree = if (itemId in items) VaultFolderTree(folders, items - itemId) else this

  /** The folder, its subfolders and theirs are removed; their items go back to the top level. */
  fun delete(folderId: String): VaultFolderTree {
    val gone = withDescendants(folderId)
    return VaultFolderTree(folders.filter { it.id !in gone }, items.filterValues { it !in gone })
  }

  /** The assignments of items of [noteFolderId] that no longer exist (deleted notes) are removed. */
  fun prune(existing: Set<Long>, noteFolderId: Long): VaultFolderTree {
    val keep = items.filter { (item, folder) -> item in existing || byId[folder]?.noteFolderId != noteFolderId }
    return if (keep.size == items.size) this else VaultFolderTree(folders, keep)
  }

  /** Whether folders of [noteFolderId] still wait for their kind (a version 1 file). */
  fun needsMigration(noteFolderId: Long): Boolean = folders.any { it.kind == null && it.noteFolderId == noteFolderId }

  /**
   * The version 1 folders of [noteFolderId] get their kind (Briefing Desktop 15, section 4.4). A
   * folder whose items are all of one kind goes to that kind; a mixed folder is split into one folder
   * per kind with the same name; an empty folder goes to Notes. A folder is needed in every kind of
   * its own items and of its subfolders, so that every subfolder keeps a parent of its kind. The copy
   * of the first kind (photos, notes, files) keeps the folder's id, the others get "<id>-<kind>".
   * Items whose kind [kindOf] does not know any more (deleted) lose their folder.
   */
  fun migrate(noteFolderId: Long, kindOf: (Long) -> VaultKind?): VaultFolderTree {
    val legacy = folders.filter { it.kind == null && it.noteFolderId == noteFolderId }
    if (legacy.isEmpty()) return this
    val legacyIds = legacy.map { it.id }.toSet()
    val own = HashMap<String, MutableSet<VaultKind>>()
    for ((item, folder) in items) {
      if (folder !in legacyIds) continue
      val k = kindOf(item) ?: continue
      own.getOrPut(folder) { LinkedHashSet() }.add(k)
    }
    val need = HashMap<String, Set<VaultKind>>()
    fun needOf(id: String, seen: Set<String>): Set<VaultKind> {
      need[id]?.let { return it }
      val s = LinkedHashSet<VaultKind>(own[id].orEmpty())
      for (c in legacy) if (c.parent == id && c.id !in seen) s.addAll(needOf(c.id, seen + id))
      val r: Set<VaultKind> = if (s.isEmpty()) setOf(VaultKind.NOTE) else s
      need[id] = r
      return r
    }
    legacy.forEach { needOf(it.id, emptySet()) }
    fun ordered(id: String): List<VaultKind> = KIND_ORDER.filter { it in need.getValue(id) }
    fun idFor(id: String, k: VaultKind): String = if (ordered(id).first() == k) id else id + "-" + VaultFolderStore.kindName(k)
    val migrated = ArrayList<VaultFolder>()
    for (f in folders) {
      if (f.id !in legacyIds) {
        migrated.add(f)
        continue
      }
      for (k in ordered(f.id)) {
        val parent = f.parent?.let { p -> if (p in legacyIds) idFor(p, k) else p }
        migrated.add(VaultFolder(idFor(f.id, k), f.name, parent, f.noteFolderId, f.createdAt, k))
      }
    }
    val newItems = LinkedHashMap<Long, String>()
    for ((item, folder) in items) {
      if (folder !in legacyIds) {
        newItems[item] = folder
        continue
      }
      val k = kindOf(item) ?: continue
      newItems[item] = idFor(folder, k)
    }
    return VaultFolderTree(migrated, newItems)
  }

  override fun equals(other: Any?): Boolean = other is VaultFolderTree && other.folders == folders && other.items == items
  override fun hashCode(): Int = folders.hashCode() * 31 + items.hashCode()

  companion object {
    /** The kinds in the vault's order: photos, notes, files. */
    val KIND_ORDER = listOf(VaultKind.PHOTO, VaultKind.NOTE, VaultKind.FILE)
  }
}

class VaultFolderStoreException(val reason: Reason, message: String) : Exception(message) {
  enum class Reason {
    /** The app keeps no database key, or the file was written under another key: it cannot be opened. */
    LOCKED,
    /** The file is not a folder file of this format. */
    UNREADABLE,
  }
}

/**
 * The folder file, `vault-folders.json` in the app's data folder (format in the Desktop 12 report;
 * version 2, with a kind per folder, in the Desktop 15 report).
 *
 * - The content (the tree as JSON) is encrypted with AES-256-GCM under a random 32-byte data key,
 *   with a fresh random 12-byte nonce on every write.
 * - The data key is stored wrapped (AES-256-GCM, random nonce) in the list `keys`. The wrap of kind
 *   `db-key` uses a key derived with HKDF-SHA256 from the chat database key the app keeps, with a
 *   random salt. Other wraps of the same data key (for example under the calculator code) can be
 *   added to the list later without encrypting the content again; a write keeps every wrap.
 * - The file is created owner-only (0600) as a temporary file in the same folder and moved over
 *   the old one atomically.
 *
 * - Version 2 (Briefing Desktop 15) adds the kind of each folder ("photos", "notes", "files"). A
 *   version 1 file is read with its folders without kind and written as version 2 at the next
 *   write; the content's AAD carries the version of the envelope, the wraps of the data key keep
 *   their version 1 labels (the data key does not change).
 *
 * A file that cannot be opened is never overwritten.
 */
class VaultFolderStore(private val dir: File, private val databaseKey: () -> ByteArray?, private val random: SecureRandom = SecureRandom()) {
  val file: File get() = File(dir, FILE_NAME)

  /** The format version of the file the last [read] found; 0 when there was none. */
  var readVersion: Int = 0
    private set

  /** The tree; an empty tree when there is no file yet. */
  fun read(): VaultFolderTree {
    val envelope = readEnvelope() ?: return VaultFolderTree().also { readVersion = 0 }
    val dataKey = unwrap(envelope)
    try {
      val plain = try {
        aesGcm(Cipher.DECRYPT_MODE, dataKey, b64(envelope.nonce), dataAad(envelope.version), b64(envelope.data))
      } catch (e: GeneralSecurityException) {
        throw VaultFolderStoreException(VaultFolderStoreException.Reason.UNREADABLE, "the content does not decrypt")
      }
      try {
        return decode(plain).also { readVersion = envelope.version }
      } finally {
        plain.fill(0)
      }
    } finally {
      dataKey.fill(0)
    }
  }

  fun write(tree: VaultFolderTree) = write(tree, VERSION)

  /** Writes [tree] in format [version]; version 1 (without kinds) only for the tests of the migration. */
  internal fun write(tree: VaultFolderTree, version: Int) {
    require(version in READABLE)
    val existing = readEnvelope()
    val dataKey: ByteArray
    val keys: List<StoredKey>
    if (existing != null) {
      dataKey = unwrap(existing)
      keys = existing.keys
    } else {
      dataKey = ByteArray(32).also { random.nextBytes(it) }
      keys = listOf(wrapForDatabase(dataKey))
    }
    val plain = encode(tree, withKinds = version >= 2)
    try {
      val nonce = ByteArray(NONCE).also { random.nextBytes(it) }
      val data = aesGcm(Cipher.ENCRYPT_MODE, dataKey, nonce, dataAad(version), plain)
      val envelope = StoredEnvelope(FORMAT, version, keys, enc(nonce), enc(data))
      writeAtomically(json.encodeToString(StoredEnvelope.serializer(), envelope).toByteArray(Charsets.UTF_8))
    } finally {
      plain.fill(0)
      dataKey.fill(0)
    }
  }

  private fun readEnvelope(): StoredEnvelope? {
    val bytes = try {
      Files.readAllBytes(file.toPath())
    } catch (e: NoSuchFileException) {
      return null
    }
    val envelope = try {
      json.decodeFromString(StoredEnvelope.serializer(), String(bytes, Charsets.UTF_8))
    } catch (e: SerializationException) {
      throw VaultFolderStoreException(VaultFolderStoreException.Reason.UNREADABLE, "$FILE_NAME is not readable")
    } catch (e: IllegalArgumentException) {
      throw VaultFolderStoreException(VaultFolderStoreException.Reason.UNREADABLE, "$FILE_NAME is not readable")
    }
    if (envelope.format != FORMAT || envelope.version !in READABLE) {
      throw VaultFolderStoreException(VaultFolderStoreException.Reason.UNREADABLE, "$FILE_NAME has another format")
    }
    return envelope
  }

  /**
   * The database key changed from [oldKey] to [newKey] (Settings > Database passphrase): the data key
   * is wrapped anew under the new key; the content and the other wraps stay as they are.
   */
  fun rewrap(oldKey: ByteArray, newKey: ByteArray) {
    val envelope = readEnvelope() ?: return
    val dataKey = unwrap(envelope, oldKey.copyOf())
    try {
      val keys = envelope.keys.filter { it.kind != KIND_DB_KEY } + wrapForDatabase(dataKey, newKey.copyOf())
      val next = StoredEnvelope(envelope.format, envelope.version, keys, envelope.nonce, envelope.data)
      writeAtomically(json.encodeToString(StoredEnvelope.serializer(), next).toByteArray(Charsets.UTF_8))
    } finally {
      dataKey.fill(0)
    }
  }

  private fun unwrap(envelope: StoredEnvelope, given: ByteArray? = null): ByteArray {
    val wrap = envelope.keys.firstOrNull { it.kind == KIND_DB_KEY }
      ?: throw VaultFolderStoreException(VaultFolderStoreException.Reason.LOCKED, "no key of kind $KIND_DB_KEY")
    val secret = given ?: databaseKey() ?: throw VaultFolderStoreException(VaultFolderStoreException.Reason.LOCKED, "the app keeps no database key")
    val kek = try {
      derive(secret, b64(wrap.salt))
    } finally {
      secret.fill(0)
    }
    try {
      return aesGcm(Cipher.DECRYPT_MODE, kek, b64(wrap.nonce), wrapAad(KIND_DB_KEY), b64(wrap.wrapped))
    } catch (e: GeneralSecurityException) {
      throw VaultFolderStoreException(VaultFolderStoreException.Reason.LOCKED, "the key does not open $FILE_NAME")
    } finally {
      kek.fill(0)
    }
  }

  private fun wrapForDatabase(dataKey: ByteArray, given: ByteArray? = null): StoredKey {
    val secret = given ?: databaseKey() ?: throw VaultFolderStoreException(VaultFolderStoreException.Reason.LOCKED, "the app keeps no database key")
    val salt = ByteArray(32).also { random.nextBytes(it) }
    val kek = try {
      derive(secret, salt)
    } finally {
      secret.fill(0)
    }
    try {
      val nonce = ByteArray(NONCE).also { random.nextBytes(it) }
      val wrapped = aesGcm(Cipher.ENCRYPT_MODE, kek, nonce, wrapAad(KIND_DB_KEY), dataKey)
      return StoredKey(KIND_DB_KEY, KDF_HKDF, enc(salt), enc(nonce), enc(wrapped))
    } finally {
      kek.fill(0)
    }
  }

  private fun writeAtomically(bytes: ByteArray) {
    dir.mkdirs()
    val tmp = if (posix) {
      Files.createTempFile(dir.toPath(), ".vault-folders", ".tmp", PosixFilePermissions.asFileAttribute(OWNER_ONLY))
    } else {
      Files.createTempFile(dir.toPath(), ".vault-folders", ".tmp")
    }
    try {
      FileChannel.open(tmp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { channel ->
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) channel.write(buffer)
        channel.force(true)
      }
      Files.move(tmp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
      Files.deleteIfExists(tmp)
    }
  }

  companion object {
    const val FILE_NAME = "vault-folders.json"
    const val FORMAT = "simplego-vault-folders"
    const val VERSION = 2
    val READABLE = setOf(1, 2)
    /** The labels of the key wraps stay those of version 1: the data key is the same. */
    private const val KEY_VERSION = 1
    const val KIND_DB_KEY = "db-key"
    const val KDF_HKDF = "hkdf-sha256"
    private const val NONCE = 12
    private fun dataAad(version: Int) = "$FORMAT/$version/data".toByteArray(Charsets.UTF_8)
    private fun wrapAad(kind: String) = "$FORMAT/$KEY_VERSION/key/$kind".toByteArray(Charsets.UTF_8)
    private val HKDF_INFO = "$FORMAT/$KEY_VERSION/kek/$KIND_DB_KEY".toByteArray(Charsets.UTF_8)

    /** The name of a kind in the file. */
    fun kindName(k: VaultKind): String = when (k) {
      VaultKind.PHOTO -> "photos"
      VaultKind.NOTE -> "notes"
      VaultKind.FILE -> "files"
    }

    fun kindOf(name: String?): VaultKind? = VaultKind.entries.firstOrNull { name != null && kindName(it) == name }
    private val OWNER_ONLY: Set<PosixFilePermission> = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
    private val posix: Boolean get() = "posix" in FileSystems.getDefault().supportedFileAttributeViews()
    private val json = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }

    /** HKDF-SHA256 (RFC 5869) with one output block: 32 bytes. */
    internal fun derive(ikm: ByteArray, salt: ByteArray): ByteArray {
      val mac = Mac.getInstance("HmacSHA256")
      mac.init(SecretKeySpec(salt, "HmacSHA256"))
      val prk = mac.doFinal(ikm)
      try {
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(HKDF_INFO)
        mac.update(1.toByte())
        return mac.doFinal()
      } finally {
        prk.fill(0)
      }
    }

    private fun aesGcm(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray, input: ByteArray): ByteArray {
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
      cipher.updateAAD(aad)
      return cipher.doFinal(input)
    }

    private fun enc(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    private fun b64(s: String): ByteArray = try {
      Base64.getDecoder().decode(s)
    } catch (e: IllegalArgumentException) {
      throw VaultFolderStoreException(VaultFolderStoreException.Reason.UNREADABLE, "$FILE_NAME is not readable")
    }

    private fun encode(tree: VaultFolderTree, withKinds: Boolean): ByteArray {
      val stored = StoredTree(
        tree.folders.map { StoredFolder(it.id, it.name, it.parent, it.noteFolderId, it.createdAt, if (withKinds) it.kind?.let(::kindName) else null) },
        tree.items.entries.sortedBy { it.key }.map { StoredItem(it.key, it.value) }
      )
      return Json.encodeToString(StoredTree.serializer(), stored).toByteArray(Charsets.UTF_8)
    }

    private fun decode(plain: ByteArray): VaultFolderTree = try {
      val t = json.decodeFromString(StoredTree.serializer(), String(plain, Charsets.UTF_8))
      VaultFolderTree(t.folders.map { VaultFolder(it.id, it.name, it.parent, it.noteFolder, it.created, kindOf(it.kind)) }, t.items.associate { it.item to it.folder })
    } catch (e: SerializationException) {
      throw VaultFolderStoreException(VaultFolderStoreException.Reason.UNREADABLE, "the content is not readable")
    } catch (e: IllegalArgumentException) {
      throw VaultFolderStoreException(VaultFolderStoreException.Reason.UNREADABLE, "the content is not readable")
    }
  }
}

@Serializable
private class StoredEnvelope(val format: String, val version: Int, val keys: List<StoredKey>, val nonce: String, val data: String)

@Serializable
private class StoredKey(val kind: String, val kdf: String, val salt: String, val nonce: String, val wrapped: String)

@Serializable
private class StoredTree(val folders: List<StoredFolder>, val items: List<StoredItem>)

@Serializable
private class StoredFolder(val id: String, val name: String, val parent: String?, @SerialName("note_folder") val noteFolder: Long, val created: Long, val kind: String? = null)

@Serializable
private class StoredItem(val item: Long, val folder: String)
