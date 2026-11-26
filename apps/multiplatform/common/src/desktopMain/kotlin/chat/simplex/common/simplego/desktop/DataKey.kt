package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.Argon2idKdf
import chat.simplex.common.simplego.activation.BouncyCastleArgon2idKdf
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * SimpleGo: the data key K of the desktop (Briefing Desktop 17, section 2), a random 256-bit key
 * that encrypts the database passphrase and the activation record (AES-256-GCM, a random 96-bit
 * nonce per write, the value's purpose as associated data). The vault's folder file is wrapped
 * under the database key, so it follows K.
 *
 * K lives only in memory, here, once it was unwrapped: never logged, never shown. [seal] and [open]
 * use it; before the first unlock there is no K and nothing can be opened.
 */
object DataKey {
  @Volatile
  private var key: ByteArray? = null

  val unlocked: Boolean get() = key != null

  /** Takes a copy of [k]; the caller wipes its own. */
  @Synchronized
  fun use(k: ByteArray) {
    require(k.size == DataKeyCrypto.KEY_BYTES)
    key?.fill(0)
    key = k.copyOf()
  }

  /** Forgets K (the tests, and the code step of an existing install before the first unlock). */
  @Synchronized
  fun forget() {
    key?.fill(0)
    key = null
  }

  /** A copy of K, or null before the first unlock; the caller wipes it. */
  @Synchronized
  fun copy(): ByteArray? = key?.copyOf()

  /** [plain] sealed under K for [purpose]; fails before the first unlock. */
  fun seal(purpose: String, plain: ByteArray): ByteArray {
    val k = copy() ?: throw IllegalStateException("the data key is locked")
    try {
      return DataKeyCrypto.seal(k, purpose, plain)
    } finally {
      k.fill(0)
    }
  }

  /** The value sealed for [purpose], or null when K is locked, the value is not sealed under K or was changed. */
  fun open(purpose: String, sealed: ByteArray): ByteArray? {
    val k = copy() ?: return null
    try {
      return DataKeyCrypto.open(k, purpose, sealed)
    } finally {
      k.fill(0)
    }
  }
}

/** The format of a value sealed under K: "SGK1", the nonce, the ciphertext with its tag. */
object DataKeyCrypto {
  const val KEY_BYTES = 32
  const val NONCE_BYTES = 12
  private val MAGIC = "SGK1".toByteArray(Charsets.US_ASCII)
  private val random = SecureRandom()

  fun randomKey(): ByteArray = ByteArray(KEY_BYTES).also { random.nextBytes(it) }

  fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

  fun isSealed(data: ByteArray): Boolean =
    data.size > MAGIC.size + NONCE_BYTES + 16 && MAGIC.indices.all { data[it] == MAGIC[it] }

  fun seal(k: ByteArray, purpose: String, plain: ByteArray): ByteArray {
    val nonce = randomBytes(NONCE_BYTES)
    val ct = gcm(Cipher.ENCRYPT_MODE, k, nonce, aad(purpose), plain)!!
    return MAGIC + nonce + ct
  }

  fun open(k: ByteArray, purpose: String, sealed: ByteArray): ByteArray? {
    if (!isSealed(sealed)) return null
    val nonce = sealed.copyOfRange(MAGIC.size, MAGIC.size + NONCE_BYTES)
    val ct = sealed.copyOfRange(MAGIC.size + NONCE_BYTES, sealed.size)
    return gcm(Cipher.DECRYPT_MODE, k, nonce, aad(purpose), ct)
  }

  private fun aad(purpose: String) = "simplego/$purpose".toByteArray(Charsets.UTF_8)

  /** AES-256-GCM with a 16-byte tag; null when the tag does not verify. */
  internal fun gcm(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray, data: ByteArray): ByteArray? {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
    cipher.updateAAD(aad)
    return try {
      cipher.doFinal(data)
    } catch (e: AEADBadTagException) {
      null
    }
  }
}

/** The Argon2id parameters of the code wrap: the phone's (64 MiB, 3 iterations, parallelism 1). */
data class CodeKdfParams(val memoryKib: Int = 64 * 1024, val iterations: Int = 3, val parallelism: Int = 1) {
  init {
    require(memoryKib in 8..MAX_MEMORY_KIB && iterations in 1..MAX_ITERATIONS && parallelism in 1..MAX_PARALLELISM)
  }

  companion object {
    const val MAX_MEMORY_KIB = 256 * 1024
    const val MAX_ITERATIONS = 16
    const val MAX_PARALLELISM = 4
  }
}

class DataKeyException(message: String) : Exception(message)

/** One wrap of K: under the calculator code, or plain (the disguise is off). */
@Serializable
class StoredWrap(
  val kind: String,
  val kdf: String? = null,
  val m: Int? = null,
  val t: Int? = null,
  val p: Int? = null,
  val salt: String? = null,
  val nonce: String? = null,
  val ct: String? = null,
  val key: String? = null,
)

@Serializable
class StoredDataKey(val version: Int, val wraps: List<StoredWrap>) {
  val hasCode: Boolean get() = wraps.any { it.kind == DataKeyStore.KIND_CODE }
  val hasPlain: Boolean get() = wraps.any { it.kind == DataKeyStore.KIND_PLAIN }
}

/**
 * SimpleGo: `data-key.json` in the data folder, owner-only (0600 from the start, atomic write): K as
 * a list of wraps, so that B18 can add the wrap under the recovery key without a new format.
 *
 * - A wrap of kind `code`: Argon2id over the normalized calculator code with the phone's parameters,
 *   then AES-256-GCM of K under the derived key.
 * - A wrap of kind `plain`: K itself, while the disguise is off (the protection of an owner-only file).
 *
 * Every change writes the whole new file first and then replaces the old one, so a crash at any
 * moment leaves a file that opens.
 */
class DataKeyStore(
  private val dir: File,
  private val kdf: Argon2idKdf = BouncyCastleArgon2idKdf,
  private val params: CodeKdfParams = CodeKdfParams(),
) {
  val file: File get() = File(dir, FILE_NAME)

  fun exists(): Boolean = file.exists()

  /** The stored wraps, or null without a file; a file that does not read is refused. */
  fun read(): StoredDataKey? {
    val bytes = try {
      Files.readAllBytes(file.toPath())
    } catch (e: NoSuchFileException) {
      return null
    }
    try {
      val stored = try {
        json.decodeFromString(StoredDataKey.serializer(), String(bytes, Charsets.UTF_8))
      } catch (e: SerializationException) {
        throw DataKeyException("$FILE_NAME is not readable")
      } catch (e: IllegalArgumentException) {
        throw DataKeyException("$FILE_NAME is not readable")
      }
      if (stored.version != VERSION) throw DataKeyException("$FILE_NAME: unknown version")
      return stored
    } finally {
      bytes.fill(0)
    }
  }

  /** A new K in a plain wrap, for an install without a data key; returns K (the caller wipes it). */
  fun create(): ByteArray {
    if (exists()) throw DataKeyException("$FILE_NAME exists")
    val k = DataKeyCrypto.randomKey()
    write(StoredDataKey(VERSION, listOf(plainWrap(k))))
    return k
  }

  /** K of the plain wrap, or null without one. */
  fun openPlain(): ByteArray? {
    val w = read()?.wraps?.firstOrNull { it.kind == KIND_PLAIN } ?: return null
    val k = w.key?.let(::unb64) ?: throw DataKeyException("$FILE_NAME: invalid plain wrap")
    if (k.size != DataKeyCrypto.KEY_BYTES) throw DataKeyException("$FILE_NAME: invalid plain wrap")
    return k
  }

  /**
   * K unwrapped with the normalized [code], or null when no code wrap opens with it. Every code wrap
   * is tried, so a wrong code takes as long as a right one.
   */
  fun unlock(code: String): ByteArray? {
    val wraps = read()?.wraps?.filter { it.kind == KIND_CODE } ?: return null
    var found: ByteArray? = null
    for (w in wraps) {
      val k = openCodeWrap(w, code)
      if (k != null && found == null) found = k else k?.fill(0)
    }
    return found
  }

  /** Step 1 of switching on: a code wrap is added beside the plain wrap. */
  fun addCodeWrap(k: ByteArray, code: String) {
    val stored = read() ?: throw DataKeyException("no $FILE_NAME")
    write(StoredDataKey(VERSION, stored.wraps.filter { it.kind != KIND_CODE } + codeWrap(k, code)))
  }

  /** Step 1 of switching off: a plain wrap is added beside the code wrap. */
  fun addPlainWrap(k: ByteArray) {
    val stored = read() ?: throw DataKeyException("no $FILE_NAME")
    write(StoredDataKey(VERSION, stored.wraps.filter { it.kind != KIND_PLAIN } + plainWrap(k)))
  }

  /** Step 2 of a switch: the wraps of [kind] are removed; refused when no other wrap would stay. */
  fun removeWraps(kind: String) {
    val stored = read() ?: throw DataKeyException("no $FILE_NAME")
    val left = stored.wraps.filter { it.kind != kind }
    if (left.none { it.kind == KIND_CODE || it.kind == KIND_PLAIN }) throw DataKeyException("$FILE_NAME would have no wrap")
    if (left.size != stored.wraps.size) write(StoredDataKey(VERSION, left))
  }

  /** A new code: the new code wrap replaces the old one in one atomic write of the whole file. */
  fun changeCode(k: ByteArray, newCode: String) {
    val stored = read() ?: throw DataKeyException("no $FILE_NAME")
    if (!stored.hasCode) throw DataKeyException("$FILE_NAME has no code wrap")
    write(StoredDataKey(VERSION, stored.wraps.filter { it.kind != KIND_CODE } + codeWrap(k, newCode)))
  }

  private fun plainWrap(k: ByteArray) = StoredWrap(kind = KIND_PLAIN, key = b64(k))

  private fun codeWrap(k: ByteArray, code: String): StoredWrap {
    val salt = DataKeyCrypto.randomBytes(SALT_BYTES)
    val nonce = DataKeyCrypto.randomBytes(DataKeyCrypto.NONCE_BYTES)
    val kek = derive(code, salt, params)
    try {
      val ct = DataKeyCrypto.gcm(Cipher.ENCRYPT_MODE, kek, nonce, WRAP_AAD, k)!!
      return StoredWrap(KIND_CODE, KDF_ARGON2ID, params.memoryKib, params.iterations, params.parallelism, b64(salt), b64(nonce), b64(ct))
    } finally {
      kek.fill(0)
    }
  }

  private fun openCodeWrap(w: StoredWrap, code: String): ByteArray? {
    if (w.kdf != KDF_ARGON2ID) return null
    val p = try {
      CodeKdfParams(w.m ?: return null, w.t ?: return null, w.p ?: return null)
    } catch (e: IllegalArgumentException) {
      return null
    }
    val salt = w.salt?.let(::unb64)?.takeIf { it.size >= 8 } ?: return null
    val nonce = w.nonce?.let(::unb64)?.takeIf { it.size == DataKeyCrypto.NONCE_BYTES } ?: return null
    val ct = w.ct?.let(::unb64) ?: return null
    val kek = derive(code, salt, p)
    try {
      return DataKeyCrypto.gcm(Cipher.DECRYPT_MODE, kek, nonce, WRAP_AAD, ct)?.takeIf { it.size == DataKeyCrypto.KEY_BYTES }
    } finally {
      kek.fill(0)
    }
  }

  private fun derive(code: String, salt: ByteArray, p: CodeKdfParams): ByteArray {
    val password = code.toByteArray(Charsets.US_ASCII)
    try {
      return kdf.derive(password, salt, p.memoryKib, p.iterations, p.parallelism, DataKeyCrypto.KEY_BYTES)
    } finally {
      password.fill(0)
    }
  }

  private fun write(stored: StoredDataKey) {
    writeOwnerOnly(dir, FILE_NAME, json.encodeToString(StoredDataKey.serializer(), stored).toByteArray(Charsets.UTF_8))
  }

  companion object {
    const val FILE_NAME = "data-key.json"
    const val VERSION = 1
    const val KIND_CODE = "code"
    const val KIND_PLAIN = "plain"
    const val KDF_ARGON2ID = "argon2id"
    const val SALT_BYTES = 16
    private val WRAP_AAD = "simplego/data-key/code".toByteArray(Charsets.US_ASCII)
    private val json = Json { prettyPrint = true; encodeDefaults = false; explicitNulls = false; ignoreUnknownKeys = true }

    private fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)

    private fun unb64(s: String): ByteArray? = try {
      Base64.getDecoder().decode(s)
    } catch (e: IllegalArgumentException) {
      null
    }
  }
}

private val OWNER_ONLY: Set<PosixFilePermission> = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)

/**
 * Writes [bytes] to [name] in [dir] owner-only from the start: a temporary file with mode 0600 in the
 * same folder, written and forced to disk, then an atomic rename over the old file. [bytes] is wiped.
 */
internal fun writeOwnerOnly(dir: File, name: String, bytes: ByteArray) {
  dir.mkdirs()
  val posix = "posix" in FileSystems.getDefault().supportedFileAttributeViews()
  val tmp = if (posix) {
    Files.createTempFile(dir.toPath(), ".$name", ".tmp", PosixFilePermissions.asFileAttribute(OWNER_ONLY))
  } else {
    Files.createTempFile(dir.toPath(), ".$name", ".tmp")
  }
  try {
    FileChannel.open(tmp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { channel ->
      val buffer = ByteBuffer.wrap(bytes)
      while (buffer.hasRemaining()) channel.write(buffer)
      channel.force(true)
    }
    Files.move(tmp, File(dir, name).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
  } finally {
    bytes.fill(0)
    Files.deleteIfExists(tmp)
  }
}
