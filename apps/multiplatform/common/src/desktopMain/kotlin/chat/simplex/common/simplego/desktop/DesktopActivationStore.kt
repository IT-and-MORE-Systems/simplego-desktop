package chat.simplex.common.simplego.desktop

import chat.simplex.common.platform.dataDir
import chat.simplex.common.simplego.activation.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.*

/** One imported file: what the format document asks an installation to keep as its record. */
class ImportedFile(val fileId: String, val kind: ActivationFileKind, val issuedAt: String) {
  override fun equals(other: Any?): Boolean = other is ImportedFile && other.fileId == fileId && other.kind == kind && other.issuedAt == issuedAt
  override fun hashCode(): Int = fileId.hashCode()
  override fun toString(): String = "ImportedFile(${kind.json}, $fileId, $issuedAt)"
}

/**
 * What the desktop keeps after an activation and its updates (format document section 6, steps 7):
 * customer, device class, network mode, the last applied sequence, the current update key, the
 * applied configuration and the record of every imported file. An installation accepts updates only
 * under its current update key (decision D6), so a rotating update replaces the key and no earlier
 * key is kept. It holds the update key and the server passwords, so [toString] shows neither.
 */
class ActivationRecord(
  val customerRef: String,
  val deviceClass: DeviceClass,
  val networkMode: NetworkMode,
  val lastSequence: Long,
  updateKey: ByteArray,
  val configuration: AppliedConfiguration,
  val imports: List<ImportedFile>,
  /** When the contact request to the support address was sent, once; null until then. */
  val supportRequestedAt: String? = null,
  /** The connection of the support contact, from the request; null until it is known. */
  val supportConnectionId: Long? = null,
  /** In `tor_optional`, the user's choice; Tor until the user chooses otherwise. */
  val torOptionalChoice: TorOptionalChoice = TorOptionalChoice.TOR,
  /** When this laptop was activated, UTC seconds; null in records written before it was kept. */
  val activatedAt: Long? = null,
) {
  private val key: ByteArray = updateKey.copyOf()

  private fun copy(
    supportRequestedAt: String? = this.supportRequestedAt,
    supportConnectionId: Long? = this.supportConnectionId,
    torOptionalChoice: TorOptionalChoice = this.torOptionalChoice,
  ) = ActivationRecord(
    customerRef, deviceClass, networkMode, lastSequence, key, configuration, imports,
    supportRequestedAt, supportConnectionId, torOptionalChoice, activatedAt
  )

  /** The record after the support request was sent; [connectionId] when the core named the connection. */
  fun withSupportRequested(at: String, connectionId: Long? = null): ActivationRecord =
    copy(supportRequestedAt = at, supportConnectionId = connectionId ?: supportConnectionId)

  /** The record with the support contact's connection found after an earlier request. */
  fun withSupportConnection(connectionId: Long): ActivationRecord = copy(supportConnectionId = connectionId)

  /** The record with the user's `tor_optional` choice. */
  fun withTorOptionalChoice(choice: TorOptionalChoice): ActivationRecord = copy(torOptionalChoice = choice)

  /**
   * When this laptop was activated, UTC seconds: [activatedAt], or for an older record the
   * activation file's issued_at.
   */
  fun activationDate(): Long? = activatedAt ?: imports.firstOrNull { it.kind == ActivationFileKind.ACTIVATION }?.let { issuedAtSeconds(it.issuedAt) }

  init {
    require(key.size == 32) { "a 32-byte update key" }
  }

  /** A copy; the caller wipes it. */
  fun updateKey(): ByteArray = key.copyOf()

  /** The state the update import checks against: the current update key only. */
  fun installation(): ActivationInstallation = ActivationInstallation(customerRef, deviceClass, listOf(key), lastSequence)

  /** The record after an update that passed the import and was confirmed; a new update key replaces the current one. */
  fun withUpdate(update: ActivationPayload): ActivationRecord {
    require(update.kind == ActivationFileKind.UPDATE && update.customerRef == customerRef && update.deviceClass == deviceClass && update.sequence > lastSequence)
    val newKey = update.updateKey()
    return try {
      ActivationRecord(
        customerRef, deviceClass, update.networkMode, update.sequence, newKey ?: key, AppliedConfiguration.of(update),
        imports + ImportedFile(update.fileId, update.kind, update.issuedAt), supportRequestedAt, supportConnectionId,
        torOptionalChoice, activatedAt
      )
    } finally {
      newKey?.fill(0)
    }
  }

  fun wipe() = key.fill(0)

  override fun toString(): String =
    "ActivationRecord(customer_ref $customerRef, ${deviceClass.json}, ${networkMode.json}, sequence $lastSequence, " +
      "${imports.size} imported files)"

  companion object {
    /** The record after an activation that passed the import, activated at [activatedAt] (UTC seconds). */
    fun fromActivation(activation: ActivationPayload, activatedAt: Long? = null): ActivationRecord {
      require(activation.kind == ActivationFileKind.ACTIVATION)
      val key = requireNotNull(activation.updateKey()) { "an activation carries an update key" }
      return try {
        ActivationRecord(
          activation.customerRef, activation.deviceClass, activation.networkMode, activation.sequence, key,
          AppliedConfiguration.of(activation), listOf(ImportedFile(activation.fileId, activation.kind, activation.issuedAt)),
          activatedAt = activatedAt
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
 * Protection (Briefing Desktop 17): the record is sealed under the data key K ([DataKey],
 * AES-256-GCM with the file's purpose as associated data), so the file holds only ciphertext; before
 * the first unlock it cannot be read. A plain record of an earlier build is still read, once, so
 * that the start of this build can seal it ([sealLegacy]). Nothing here is logged or shown.
 */
class DesktopActivationStore(private val dir: File) {
  val file: File get() = File(dir, FILE_NAME)

  /** Whether the app was activated: the file exists, whether or not it can be read now. */
  fun exists(): Boolean = file.exists()

  /** The stored record, or null when the app was never activated; a sealed record needs K. */
  fun read(): ActivationRecord? {
    val bytes = try {
      Files.readAllBytes(file.toPath())
    } catch (e: NoSuchFileException) {
      return null
    }
    try {
      val content = if (DataKeyCrypto.isSealed(bytes)) {
        DataKey.open(PURPOSE, bytes) ?: throw ActivationStoreException("$FILE_NAME cannot be opened")
      } else {
        bytes.copyOf()
      }
      try {
        return parse(content)
      } finally {
        content.fill(0)
      }
    } finally {
      bytes.fill(0)
    }
  }

  /** Whether the file is a plain record of a build before the data key. */
  fun isLegacyPlain(): Boolean {
    val bytes = try {
      Files.readAllBytes(file.toPath())
    } catch (e: NoSuchFileException) {
      return false
    }
    try {
      return !DataKeyCrypto.isSealed(bytes)
    } finally {
      bytes.fill(0)
    }
  }

  /** A plain record of an earlier build, sealed under K in place (one atomic write). */
  fun sealLegacy() {
    if (!isLegacyPlain()) return
    val record = read() ?: return
    try {
      write(record)
    } finally {
      record.wipe()
    }
  }

  private fun parse(bytes: ByteArray): ActivationRecord {
    val stored = try {
      json.decodeFromString(StoredActivation.serializer(), String(bytes, Charsets.UTF_8))
    } catch (e: SerializationException) {
      throw ActivationStoreException("$FILE_NAME is not readable")
    } catch (e: IllegalArgumentException) {
      throw ActivationStoreException("$FILE_NAME is not readable")
    }
    return stored.toRecord()
  }

  /** Writes [record] sealed under K; fails before the first unlock. */
  fun write(record: ActivationRecord) {
    val bytes = json.encodeToString(StoredActivation.serializer(), StoredActivation.of(record)).toByteArray(Charsets.UTF_8)
    val sealed = try {
      DataKey.seal(PURPOSE, bytes)
    } finally {
      bytes.fill(0)
    }
    writeOwnerOnly(dir, FILE_NAME, sealed)
  }

  companion object {
    const val FILE_NAME = "activation.json"
    const val PURPOSE = "activation.json"
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    /** The store in the app's data folder. */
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
  @SerialName("update_key") val updateKey: StoredUpdateKey,
  val configuration: StoredConfiguration,
  val imports: List<StoredImport>,
  @SerialName("support_requested_at") val supportRequestedAt: String? = null,
  @SerialName("support_connection_id") val supportConnectionId: Long? = null,
  @SerialName("tor_optional_choice") val torOptionalChoice: String? = null,
  @SerialName("activated_at") val activatedAt: Long? = null,
) {
  fun toRecord(): ActivationRecord {
    fun bad(what: String): Nothing = throw ActivationStoreException("$FORMAT_NAME: invalid $what")
    if (format != FORMAT) bad("format")
    val device = DeviceClass.fromJson(deviceClass) ?: bad("device_class")
    val mode = NetworkMode.fromJson(networkMode) ?: bad("network_mode")
    val choice = when (torOptionalChoice) {
      null, CHOICE_TOR -> TorOptionalChoice.TOR
      CHOICE_DIRECT -> TorOptionalChoice.DIRECT
      else -> bad("tor_optional_choice")
    }
    val key = lowerHexToBytes(updateKey.key, 32) ?: bad("update key")
    try {
      if (lowerHexToBytes(updateKey.id, 16) == null || updateKeyIdHex(key) != updateKey.id) bad("update key id")
      val imported = imports.map { ImportedFile(it.fileId, ActivationFileKind.fromJson(it.kind) ?: bad("import kind"), it.issuedAt) }
      return ActivationRecord(
        customerRef, device, mode, lastSequence, key,
        AppliedConfiguration(mode, configuration.smp, configuration.xftp, configuration.supportAddress), imported,
        supportRequestedAt, supportConnectionId, choice, activatedAt
      )
    } finally {
      key.fill(0)
    }
  }

  companion object {
    const val FORMAT = 1
    const val CHOICE_TOR = "tor"
    const val CHOICE_DIRECT = "direct"
    const val FORMAT_NAME = DesktopActivationStore.FILE_NAME

    fun of(r: ActivationRecord): StoredActivation {
      val key = r.updateKey()
      return try {
        StoredActivation(
          FORMAT, r.customerRef, r.deviceClass.json, r.networkMode.json, r.lastSequence,
          StoredUpdateKey(updateKeyIdHex(key), key.toHex()),
          StoredConfiguration(r.configuration.smpServers, r.configuration.xftpServers, r.configuration.supportAddress),
          r.imports.map { StoredImport(it.fileId, it.kind.json, it.issuedAt) },
          r.supportRequestedAt,
          r.supportConnectionId,
          if (r.torOptionalChoice == TorOptionalChoice.DIRECT) CHOICE_DIRECT else CHOICE_TOR,
          r.activatedAt,
        )
      } finally {
        key.fill(0)
      }
    }
  }
}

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

/** issued_at of the format (RFC 3339, UTC) in seconds, or null when it cannot be read. */
internal fun issuedAtSeconds(issuedAt: String): Long? = try {
  kotlinx.datetime.Instant.parse(issuedAt).epochSeconds
} catch (e: IllegalArgumentException) {
  null
}
