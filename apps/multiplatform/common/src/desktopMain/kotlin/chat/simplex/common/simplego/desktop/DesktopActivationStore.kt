package chat.simplex.common.simplego.desktop

import chat.simplex.common.platform.dataDir
import chat.simplex.common.simplego.activation.*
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

/** One imported file: what the format document asks an installation to keep as its record. */
class ImportedFile(val fileId: String, val kind: ActivationFileKind, val issuedAt: String) {
  override fun equals(other: Any?): Boolean = other is ImportedFile && other.fileId == fileId && other.kind == kind && other.issuedAt == issuedAt
  override fun hashCode(): Int = fileId.hashCode()
  override fun toString(): String = "ImportedFile(${kind.json}, $fileId, $issuedAt)"
}

/**
 * What the desktop keeps after an activation and its updates (format document section 6, steps 7):
 * customer, device class, network mode, the last applied sequence, the update keys (the current one
 * first, then the earlier ones), the applied configuration and the record of every imported file.
 * It holds the update keys and the server passwords, so [toString] shows neither.
 */
class ActivationRecord(
  val customerRef: String,
  val deviceClass: DeviceClass,
  val networkMode: NetworkMode,
  val lastSequence: Long,
  updateKeys: List<ByteArray>,
  val configuration: AppliedConfiguration,
  val imports: List<ImportedFile>,
) {
  private val keys: List<ByteArray> = updateKeys.map { it.copyOf() }

  init {
    require(keys.isNotEmpty() && keys.all { it.size == 32 }) { "at least one 32-byte update key" }
  }

  /** Copies; the caller wipes them. */
  fun updateKeys(): List<ByteArray> = keys.map { it.copyOf() }

  /**
   * The state the update import checks against. It offers the current update key only, as section 6
   * names "the stored update key"; the earlier keys are kept on record.
   */
  fun installation(): ActivationInstallation = ActivationInstallation(customerRef, deviceClass, listOf(keys.first()), lastSequence)

  /** The record after an update that passed the import and was confirmed. */
  fun withUpdate(update: ActivationPayload): ActivationRecord {
    require(update.kind == ActivationFileKind.UPDATE && update.customerRef == customerRef && update.deviceClass == deviceClass && update.sequence > lastSequence)
    val newKey = update.updateKey()
    val newKeys = if (newKey == null || newKey.contentEquals(keys.first())) keys else listOf(newKey) + keys.filter { !it.contentEquals(newKey) }
    return try {
      ActivationRecord(
        customerRef, deviceClass, update.networkMode, update.sequence, newKeys, AppliedConfiguration.of(update),
        imports + ImportedFile(update.fileId, update.kind, update.issuedAt)
      )
    } finally {
      newKey?.fill(0)
    }
  }

  fun wipe() = keys.forEach { it.fill(0) }

  override fun toString(): String =
    "ActivationRecord(customer_ref $customerRef, ${deviceClass.json}, ${networkMode.json}, sequence $lastSequence, " +
      "${keys.size} update keys, ${imports.size} imported files)"

  companion object {
    /** The record after an activation that passed the import. */
    fun fromActivation(activation: ActivationPayload): ActivationRecord {
      require(activation.kind == ActivationFileKind.ACTIVATION)
      val key = requireNotNull(activation.updateKey()) { "an activation carries an update key" }
      return try {
        ActivationRecord(
          activation.customerRef, activation.deviceClass, activation.networkMode, activation.sequence, listOf(key),
          AppliedConfiguration.of(activation), listOf(ImportedFile(activation.fileId, activation.kind, activation.issuedAt))
        )
      } finally {
        key.fill(0)
      }
    }
  }
}

class ActivationStoreException(message: String) : Exception(message)

/**
 * SimpleGo: the activation record of the desktop in one file, activation.json in the app's data
 * folder. The file is created with mode 0600 from the start (a temporary file with that mode in the
 * same folder, then an atomic rename), so no other user can read it at any moment.
 *
 * Protection: the same as the database passphrase of the desktop, which is kept unencrypted in
 * settings.properties (the desktop cryptor is a no-op); this file is additionally limited to its
 * owner. Nothing here is logged or shown.
 */
class DesktopActivationStore(private val dir: File) {
  val file: File get() = File(dir, FILE_NAME)

  /** The stored record, or null when the app was never activated. */
  fun read(): ActivationRecord? {
    val bytes = try {
      Files.readAllBytes(file.toPath())
    } catch (e: NoSuchFileException) {
      return null
    }
    try {
      val stored = try {
        json.decodeFromString(StoredActivation.serializer(), String(bytes, Charsets.UTF_8))
      } catch (e: SerializationException) {
        throw ActivationStoreException("$FILE_NAME is not readable")
      } catch (e: IllegalArgumentException) {
        throw ActivationStoreException("$FILE_NAME is not readable")
      }
      return stored.toRecord()
    } finally {
      bytes.fill(0)
    }
  }

  fun write(record: ActivationRecord) {
    dir.mkdirs()
    val bytes = json.encodeToString(StoredActivation.serializer(), StoredActivation.of(record)).toByteArray(Charsets.UTF_8)
    val target = file.toPath()
    val tmp = if (posix) {
      Files.createTempFile(dir.toPath(), ".activation", ".tmp", PosixFilePermissions.asFileAttribute(OWNER_ONLY))
    } else {
      Files.createTempFile(dir.toPath(), ".activation", ".tmp")
    }
    try {
      FileChannel.open(tmp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { channel ->
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) channel.write(buffer)
        channel.force(true)
      }
      Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
      bytes.fill(0)
      Files.deleteIfExists(tmp)
    }
  }

  companion object {
    const val FILE_NAME = "activation.json"
    private val OWNER_ONLY: Set<PosixFilePermission> = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE)
    private val posix: Boolean get() = "posix" in FileSystems.getDefault().supportedFileAttributeViews()
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    /** The store in the app's data folder. Nothing opens it before Desktop 08. */
    fun inDataFolder(): DesktopActivationStore = DesktopActivationStore(dataDir)
  }
}

@Serializable
private class StoredActivation(
  val format: Int,
  @SerialName("customer_ref") val customerRef: String,
  @SerialName("device_class") val deviceClass: String,
  @SerialName("network_mode") val networkMode: String,
  @SerialName("last_sequence") val lastSequence: Long,
  @SerialName("update_keys") val updateKeys: List<StoredUpdateKey>,
  val configuration: StoredConfiguration,
  val imports: List<StoredImport>,
) {
  fun toRecord(): ActivationRecord {
    fun bad(what: String): Nothing = throw ActivationStoreException("$FORMAT_NAME: invalid $what")
    if (format != FORMAT) bad("format")
    val device = DeviceClass.fromJson(deviceClass) ?: bad("device_class")
    val mode = NetworkMode.fromJson(networkMode) ?: bad("network_mode")
    if (updateKeys.isEmpty()) bad("update_keys")
    val keys = updateKeys.map { stored ->
      val key = lowerHexToBytes(stored.key, 32) ?: bad("update key")
      if (lowerHexToBytes(stored.id, 16) == null || updateKeyIdHex(key) != stored.id) bad("update key id")
      key
    }
    val imported = imports.map { ImportedFile(it.fileId, ActivationFileKind.fromJson(it.kind) ?: bad("import kind"), it.issuedAt) }
    return try {
      ActivationRecord(
        customerRef, device, mode, lastSequence, keys,
        AppliedConfiguration(mode, configuration.smp, configuration.xftp, configuration.supportAddress), imported
      )
    } finally {
      keys.forEach { it.fill(0) }
    }
  }

  companion object {
    const val FORMAT = 1
    const val FORMAT_NAME = DesktopActivationStore.FILE_NAME

    fun of(r: ActivationRecord): StoredActivation {
      val keys = r.updateKeys()
      return try {
        StoredActivation(
          FORMAT, r.customerRef, r.deviceClass.json, r.networkMode.json, r.lastSequence,
          keys.map { StoredUpdateKey(updateKeyIdHex(it), it.toHex()) },
          StoredConfiguration(r.configuration.smpServers, r.configuration.xftpServers, r.configuration.supportAddress),
          r.imports.map { StoredImport(it.fileId, it.kind.json, it.issuedAt) },
        )
      } finally {
        keys.forEach { it.fill(0) }
      }
    }
  }
}

// The current key is the first in the list.
@Serializable
private class StoredUpdateKey(val id: String, val key: String)

@Serializable
private class StoredConfiguration(
  val smp: List<String>,
  val xftp: List<String>,
  @SerialName("support_address") val supportAddress: String,
)

@Serializable
private class StoredImport(
  @SerialName("file_id") val fileId: String,
  val kind: String,
  @SerialName("issued_at") val issuedAt: String,
)

private fun updateKeyIdHex(key: ByteArray): String = updateKeyId(key).toHex()
