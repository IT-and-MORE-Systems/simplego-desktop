package chat.simplex.common.simplego.activation

/**
 * What an installation keeps from its imports for the update checks (section 6, update steps 4 and
 * 5). [updateKeys] are the stored update keys the caller accepts; the update key id in the file's
 * salt field selects one of them. The keys are copied; [wipe] clears the copies.
 */
class ActivationInstallation(
  val customerRef: String,
  val deviceClass: DeviceClass,
  updateKeys: List<ByteArray>,
  val lastSequence: Long,
) {
  private val keys: List<ByteArray> = updateKeys.map { it.copyOf() }

  internal val updateKeys: List<ByteArray> get() = keys

  fun wipe() = keys.forEach { it.fill(0) }

  override fun toString(): String =
    "ActivationInstallation(customer_ref $customerRef, ${deviceClass.json}, ${keys.size} update keys, last sequence $lastSequence)"
}

/**
 * Steps 4 and 5 of section 6 for an update file that passed [VerifiedActivationFile.read]: decrypts
 * with the stored update key, checks the payload, then that customer_ref and device_class are the
 * installation's and that sequence is greater than the last applied one (an old update cannot be
 * replayed), and the network mode rules. Showing the change and the confirmation (step 6) are the
 * caller's; [summariseUpdate] gives what to show. The plaintext is cleared before this returns.
 */
fun VerifiedActivationFile.openUpdate(installation: ActivationInstallation): ActivationResult<ActivationPayload> = refusalsAsResult {
  val plaintext = decryptWithUpdateKeys(installation.updateKeys)
  val payload = try {
    ActivationPayload.parse(plaintext, ActivationFileKind.UPDATE)
  } finally {
    plaintext.fill(0)
  }
  try {
    if (payload.customerRef != installation.customerRef) {
      throw ActivationRefusal(RefusalReason.CUSTOMER_MISMATCH, "the update is for another customer")
    }
    if (payload.deviceClass != installation.deviceClass) {
      throw ActivationRefusal(RefusalReason.DEVICE_CLASS_MISMATCH, "the file is for another device class")
    }
    if (payload.sequence <= installation.lastSequence) {
      throw ActivationRefusal(RefusalReason.REPLAYED_SEQUENCE, "the update is not newer than the last applied one")
    }
    payload.checkNetworkMode()
  } catch (e: ActivationRefusal) {
    payload.wipe()
    throw e
  }
  payload
}

/** Steps 1 to 5 for an update file in one call. */
fun ActivationImport.importUpdate(
  file: ByteArray,
  trustedKeys: List<TrustedActivationKey>,
  installation: ActivationInstallation,
): ActivationResult<ActivationPayload> = when (val verified = VerifiedActivationFile.read(file, trustedKeys)) {
  is ActivationResult.Refused -> verified
  is ActivationResult.Success -> verified.value.openUpdate(installation)
}

/** The configuration an installation applied last: servers, support address and network mode. */
class AppliedConfiguration(
  val networkMode: NetworkMode,
  val smpServers: List<String>,
  val xftpServers: List<String>,
  val supportAddress: String,
) {
  override fun toString(): String =
    "AppliedConfiguration(${networkMode.json}, ${smpServers.size} smp, ${xftpServers.size} xftp, support address <hidden>)"

  companion object {
    fun of(payload: ActivationPayload) =
      AppliedConfiguration(payload.networkMode, payload.smpServers, payload.xftpServers, payload.supportAddress)
  }
}

/** A server in a change summary: its protocol and hosts only, never the password or fingerprint. */
class ServerHosts(val protocol: String, val hosts: List<String>) {
  override fun equals(other: Any?): Boolean = other is ServerHosts && other.protocol == protocol && other.hosts == hosts
  override fun hashCode(): Int = protocol.hashCode() * 31 + hosts.hashCode()
  override fun toString(): String = "$protocol ${hosts.joinToString(",")}"
}

/**
 * What an update changes (section 6, update step 6). A server counts as added or removed when its
 * whole address differs, so a changed password or fingerprint shows the same hosts as removed and
 * added. [networkModeLessStrict] is set for `tor_required` to `tor_optional` or `direct`, and
 * `tor_optional` to `direct`; the summary must name that change explicitly.
 */
class ActivationChangeSummary(
  val serversAdded: List<ServerHosts>,
  val serversRemoved: List<ServerHosts>,
  val supportAddressChanged: Boolean,
  val oldNetworkMode: NetworkMode,
  val newNetworkMode: NetworkMode,
) {
  val networkModeLessStrict: Boolean get() = newNetworkMode.isLessStrictThan(oldNetworkMode)
  val networkModeChanged: Boolean get() = newNetworkMode != oldNetworkMode
  val hasChanges: Boolean get() = serversAdded.isNotEmpty() || serversRemoved.isNotEmpty() || supportAddressChanged || networkModeChanged

  override fun toString(): String =
    "ActivationChangeSummary(added $serversAdded, removed $serversRemoved, support address changed $supportAddressChanged, " +
      "network mode ${oldNetworkMode.json} to ${newNetworkMode.json}${if (networkModeLessStrict) ", less strict" else ""})"
}

/** Compares the stored configuration with an update. A pure function: nothing is applied. */
fun summariseUpdate(stored: AppliedConfiguration, update: ActivationPayload): ActivationChangeSummary {
  fun diff(protocol: String, from: List<String>, to: List<String>): Pair<List<ServerHosts>, List<ServerHosts>> {
    val added = to.filter { it !in from }.distinct().map { ServerHosts(protocol, hostsOf(it, protocol)) }
    val removed = from.filter { it !in to }.distinct().map { ServerHosts(protocol, hostsOf(it, protocol)) }
    return added to removed
  }
  val (smpAdded, smpRemoved) = diff("smp", stored.smpServers, update.smpServers)
  val (xftpAdded, xftpRemoved) = diff("xftp", stored.xftpServers, update.xftpServers)
  return ActivationChangeSummary(
    serversAdded = smpAdded + xftpAdded,
    serversRemoved = smpRemoved + xftpRemoved,
    supportAddressChanged = stored.supportAddress != update.supportAddress,
    oldNetworkMode = stored.networkMode,
    newNetworkMode = update.networkMode,
  )
}

// Stored addresses passed the same checks when they were imported; one that does not parse shows no host.
private fun hostsOf(address: String, scheme: String): List<String> =
  try {
    ServerAddress.parse(address, scheme).hosts
  } catch (e: ActivationRefusal) {
    emptyList()
  }
