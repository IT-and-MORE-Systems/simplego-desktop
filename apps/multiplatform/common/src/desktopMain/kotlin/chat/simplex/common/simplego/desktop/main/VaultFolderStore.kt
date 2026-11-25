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

/** A folder of the vault; [parent] null is the top level of the private notes [noteFolderId]. */
data class VaultFolder(val id: String, val name: String, val parent: String?, val noteFolderId: Long, val createdAt: Long)

/**
 * SimpleGo: the folders of the vault (Briefing Desktop 12). The core has no folders, so the tree and
 * the assignment of the private notes' items (by item id) to the folders are kept by the desktop.
 * An item belongs to at most one folder; an item without a folder is at the top level. Immutable:
 * every change returns a new tree.
 */
class VaultFolderTree(val folders: List<VaultFolder> = emptyList(), val items: Map<Long, String> = emptyMap()) {
  private val byId: Map<String, VaultFolder> = folders.associateBy { it.id }

  fun folder(id: String?): VaultFolder? = id?.let { byId[it] }

  /** The folders directly in [parent] (null: the top level of [noteFolderId]), in the order they were created. */
  fun children(parent: String?, noteFolderId: Long): List<VaultFolder> =
    folders.filter { it.parent == parent && (parent != null || it.noteFolderId == noteFolderId) }

  /** The items directly in [folderId]. */
  fun itemsIn(folderId: String): Set<Long> = items.filterValues { it == folderId }.keys

  fun folderOf(itemId: Long): String? = items[itemId]

  /** What a folder shows as its count: its subfolders and its items, as in the design. */
  fun count(folderId: String): Int = folders.count { it.parent == folderId } + items.values.count { it == folderId }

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

  /** A new folder named [name] (trimmed, not empty) in [parent]; null when the name is empty or the parent does not exist. */
  fun create(name: String, parent: String?, noteFolderId: Long, id: String, now: Long): VaultFolderTree? {
    val n = name.trim()
    if (n.isEmpty() || byId.containsKey(id)) return null
    if (parent != null && !byId.containsKey(parent)) return null
    val nf = if (parent != null) byId.getValue(parent).noteFolderId else noteFolderId
    return VaultFolderTree(folders + VaultFolder(id, n, parent, nf, now), items)
  }

  /** [itemId] moved into [folderId]; null [folderId] puts it back to the top level. */
  fun assign(itemId: Long, folderId: String?): VaultFolderTree = when {
    folderId == null -> VaultFolderTree(folders, items - itemId)
    byId.containsKey(folderId) -> VaultFolderTree(folders, items + (itemId to folderId))
    else -> this
  }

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

  override fun equals(other: Any?): Boolean = other is VaultFolderTree && other.folders == folders && other.items == items
  override fun hashCode(): Int = folders.hashCode() * 31 + items.hashCode()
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
 * The folder file, `vault-folders.json` in the app's data folder (format in the Desktop 12 report).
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
 * A file that cannot be opened is never overwritten.
 */
class VaultFolderStore(private val dir: File, private val databaseKey: () -> ByteArray?, private val random: SecureRandom = SecureRandom()) {
  val file: File get() = File(dir, FILE_NAME)

  /** The tree; an empty tree when there is no file yet. */
  fun read(): VaultFolderTree {
    val envelope = readEnvelope() ?: return VaultFolderTree()
    val dataKey = unwrap(envelope)
    try {
      val plain = try {
        aesGcm(Cipher.DECRYPT_MODE, dataKey, b64(envelope.nonce), DATA_AAD, b64(envelope.data))
      } catch (e: GeneralSecurityException) {
        throw VaultFolderStoreException(VaultFolderStoreException.Reason.UNREADABLE, "the content does not decrypt")
      }
      try {
        return decode(plain)
      } finally {
        plain.fill(0)
      }
    } finally {
      dataKey.fill(0)
    }
  }

  fun write(tree: VaultFolderTree) {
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
    val plain = encode(tree)
    try {
      val nonce = ByteArray(NONCE).also { random.nextBytes(it) }
      val data = aesGcm(Cipher.ENCRYPT_MODE, dataKey, nonce, DATA_AAD, plain)
      val envelope = StoredEnvelope(FORMAT, VERSION, keys, enc(nonce), enc(data))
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
    if (envelope.format != FORMAT || envelope.version != VERSION) {
      throw VaultFolderStoreException(VaultFolderStoreException.Reason.UNREADABLE, "$FILE_NAME has another format")
    }
    return envelope
  }

  private fun unwrap(envelope: StoredEnvelope): ByteArray {
    val wrap = envelope.keys.firstOrNull { it.kind == KIND_DB_KEY }
      ?: throw VaultFolderStoreException(VaultFolderStoreException.Reason.LOCKED, "no key of kind $KIND_DB_KEY")
    val secret = databaseKey() ?: throw VaultFolderStoreException(VaultFolderStoreException.Reason.LOCKED, "the app keeps no database key")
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

  private fun wrapForDatabase(dataKey: ByteArray): StoredKey {
    val secret = databaseKey() ?: throw VaultFolderStoreException(VaultFolderStoreException.Reason.LOCKED, "the app keeps no database key")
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
    const val VERSION = 1
    const val KIND_DB_KEY = "db-key"
    const val KDF_HKDF = "hkdf-sha256"
    private const val NONCE = 12
    private val DATA_AAD = "$FORMAT/$VERSION/data".toByteArray(Charsets.UTF_8)
    private fun wrapAad(kind: String) = "$FORMAT/$VERSION/key/$kind".toByteArray(Charsets.UTF_8)
    private val HKDF_INFO = "$FORMAT/$VERSION/kek/$KIND_DB_KEY".toByteArray(Charsets.UTF_8)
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

    private fun encode(tree: VaultFolderTree): ByteArray {
      val stored = StoredTree(
        tree.folders.map { StoredFolder(it.id, it.name, it.parent, it.noteFolderId, it.createdAt) },
        tree.items.entries.sortedBy { it.key }.map { StoredItem(it.key, it.value) }
      )
      return Json.encodeToString(StoredTree.serializer(), stored).toByteArray(Charsets.UTF_8)
    }

    private fun decode(plain: ByteArray): VaultFolderTree = try {
      val t = json.decodeFromString(StoredTree.serializer(), String(plain, Charsets.UTF_8))
      VaultFolderTree(t.folders.map { VaultFolder(it.id, it.name, it.parent, it.noteFolder, it.created) }, t.items.associate { it.item to it.folder })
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
private class StoredFolder(val id: String, val name: String, val parent: String?, @SerialName("note_folder") val noteFolder: Long, val created: Long)

@Serializable
private class StoredItem(val item: Long, val folder: String)
