package chat.simplex.common.simplego.desktop

import chat.simplex.common.model.*
import chat.simplex.common.platform.chatModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** What one attempt of the support request came to. */
enum class SupportOutcome {
  /** The request was sent; the pending contact is in the chat list. */
  SENT,
  /** There is nothing to send any more (already requested or connected, or not a contact address). */
  DONE,
  /** Not sent this time (no network, the chat not running); tried again at the next start. */
  FAILED,
}

/** One attempt and, where the core named it, the support contact's connection. */
class SupportAttempt(val outcome: SupportOutcome, val connectionId: Long? = null)

/** The chat core as far as the support request needs it; the tests use a fake. */
interface SupportContactCore {
  suspend fun requestContact(supportAddress: String): SupportAttempt
  /**
   * For a request sent before the connection was kept (Desktop 08): the pending contact request
   * made through a contact address, if there is exactly one; null otherwise.
   */
  fun findPendingRequest(): Long?
}

/**
 * SimpleGo: after the activation's servers are applied, a contact request to the support address of
 * the record (decision D3), in the background: nothing waits for it and nothing is shown when it
 * fails. Until it was sent once, it is tried again at every start of the chat; afterwards never
 * again. The support contact then waits in the chat list, as upstream shows a pending contact
 * request, until the support accepts it. The address comes only from the record and is never
 * logged.
 */
class SupportRequest(
  private val store: DesktopActivationStore,
  private val core: SupportContactCore,
  private val now: () -> String,
  private val log: (String) -> Unit,
) {
  private val running = AtomicBoolean(false)

  /**
   * One attempt, if the record still needs one. Returns null when nothing was tried. A request sent
   * before its connection was kept gets the connection found once, without sending anything.
   */
  suspend fun ensureRequested(): SupportOutcome? {
    if (!running.compareAndSet(false, true)) return null
    try {
      val record = try {
        store.read()
      } catch (e: ActivationStoreException) {
        null
      } ?: return null
      try {
        if (record.supportRequestedAt != null) {
          if (record.supportConnectionId == null) {
            core.findPendingRequest()?.let { id ->
              val found = record.withSupportConnection(id)
              try {
                store.write(found)
              } finally {
                found.wipe()
              }
            }
          }
          return null
        }
        val attempt = try {
          core.requestContact(record.configuration.supportAddress)
        } catch (e: Exception) {
          SupportAttempt(SupportOutcome.FAILED)
        }
        val outcome = attempt.outcome
        log("SupportRequest: ${outcome.name.lowercase()}")
        if (outcome != SupportOutcome.FAILED) {
          val sent = record.withSupportRequested(now(), attempt.connectionId)
          try {
            store.write(sent)
          } finally {
            sent.wipe()
          }
        }
        return outcome
      } finally {
        record.wipe()
      }
    } finally {
      running.set(false)
    }
  }
}

/**
 * The production [SupportContactCore]: the existing connect commands of upstream for a contact
 * address, sent without the chat console log, because they carry the address. The pending contact
 * is put into the chat list as upstream does after a connect.
 */
class CoreSupportContact(private val userId: Long) : SupportContactCore {
  private suspend fun send(cmd: CC): API = ChatController.sendCmd(null, cmd, log = false)

  override suspend fun requestContact(supportAddress: String): SupportAttempt {
    if (chatModel.chatRunning.value != true) return SupportAttempt(SupportOutcome.FAILED)
    val planned = send(CC.APIConnectPlan(userId, supportAddress))
    if (planned !is API.Result || planned.res !is CR.CRConnectionPlan) return SupportAttempt(SupportOutcome.FAILED)
    val plan = planned.res.connectionPlan
    return when (val addressPlan = (plan as? ConnectionPlan.ContactAddress)?.contactAddressPlan) {
      is ContactAddressPlan.Ok -> {
        val r = send(CC.APIConnect(userId, incognito = false, planned.res.connLink))
        val pending = when {
          r is API.Result && r.res is CR.SentInvitation -> r.res.connection
          r is API.Result && r.res is CR.SentConfirmation -> r.res.connection
          else -> null
        }
        if (pending == null) {
          SupportAttempt(SupportOutcome.FAILED)
        } else {
          withContext(Dispatchers.Main) { chatModel.chatsContext.updateContactConnection(null, pending) }
          SupportAttempt(SupportOutcome.SENT, pending.pccConnId)
        }
      }
      // already requested or connected, for example after the record was written again
      is ContactAddressPlan.ConnectingProhibit -> SupportAttempt(SupportOutcome.DONE, addressPlan.contact.activeConn?.connId)
      is ContactAddressPlan.Known -> SupportAttempt(SupportOutcome.DONE, addressPlan.contact.activeConn?.connId)
      is ContactAddressPlan.ContactViaAddress -> SupportAttempt(SupportOutcome.DONE, addressPlan.contact.activeConn?.connId)
      is ContactAddressPlan.ConnectingConfirmReconnect -> SupportAttempt(SupportOutcome.DONE, findPendingRequest())
      is ContactAddressPlan.OwnLink -> SupportAttempt(SupportOutcome.DONE)
      null -> SupportAttempt(if (plan is ConnectionPlan.Error) SupportOutcome.FAILED else SupportOutcome.DONE)
    }
  }

  // The pending connection does not carry the address it was made with, so it is found as the one
  // contact request made through a contact address (not a group link)
  override fun findPendingRequest(): Long? = chatModel.chatsContext.chats.value
    .mapNotNull { (it.chatInfo as? ChatInfo.ContactConnection)?.contactConnection }
    .filter { it.viaContactUri && it.groupLinkId == null }
    .singleOrNull()?.pccConnId
}
