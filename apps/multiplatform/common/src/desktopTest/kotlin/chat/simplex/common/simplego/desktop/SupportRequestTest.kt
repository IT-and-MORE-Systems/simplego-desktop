package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class SupportRequestTest {
  init {
    // the record is sealed under the data key (Briefing Desktop 17)
    DataKey.use(DataKeyCrypto.randomKey())
  }

  private val dir: File = Files.createTempDirectory("simplego-support-test").toFile()
  private val store = DesktopActivationStore(dir)
  private val payload: ActivationPayload by lazy {
    val v = SxactVectors.all.single { it.name == "activation-desktop" }
    assertSuccess(ActivationImport.importActivation(v.bytes, v.trustedKeys, v.code!!, DeviceClass.DESKTOP))
  }

  @AfterTest
  fun cleanUp() {
    dir.deleteRecursively()
  }

  private class FakeCore(var outcomes: MutableList<SupportOutcome>, val connectionId: Long? = null, val pending: Long? = null) : SupportContactCore {
    val addresses = mutableListOf<String>()
    var searches = 0
    var gate: CompletableDeferred<Unit>? = null
    override suspend fun requestContact(supportAddress: String): SupportAttempt {
      addresses += supportAddress
      gate?.await()
      return SupportAttempt(outcomes.removeAt(0), connectionId)
    }
    override fun findPendingRequest(): Long? {
      searches++
      return pending
    }
  }

  private fun request(core: SupportContactCore, logs: MutableList<String> = mutableListOf()) =
    SupportRequest(store, core, { "2026-11-21T12:00:00Z" }, { logs += it })

  private fun activated() = store.write(ActivationRecord.fromActivation(payload))

  @Test
  fun sentOnceAndNeverAgain() = runBlocking {
    activated()
    val core = FakeCore(mutableListOf(SupportOutcome.SENT))
    val logs = mutableListOf<String>()
    assertEquals(SupportOutcome.SENT, request(core, logs).ensureRequested())
    assertEquals(listOf(payload.supportAddress), core.addresses, "the address comes from the record")
    assertEquals("2026-11-21T12:00:00Z", store.read()!!.supportRequestedAt)
    assertNull(request(core).ensureRequested(), "at the next start nothing is sent")
    assertEquals(1, core.addresses.size)
    assertEquals(listOf("SupportRequest: sent"), logs)
    logs.forEach { assertFalse(it.contains(payload.supportAddress)) }
  }

  @Test
  fun aFailedRequestIsTriedAgainAtTheNextStart() = runBlocking {
    activated()
    val core = FakeCore(mutableListOf(SupportOutcome.FAILED, SupportOutcome.FAILED, SupportOutcome.SENT))
    assertEquals(SupportOutcome.FAILED, request(core).ensureRequested())
    assertNull(store.read()!!.supportRequestedAt)
    assertEquals(SupportOutcome.FAILED, request(core).ensureRequested())
    assertEquals(SupportOutcome.SENT, request(core).ensureRequested())
    assertNull(request(core).ensureRequested())
    assertEquals(3, core.addresses.size)
  }

  @Test
  fun anErrorCountsAsFailed() = runBlocking {
    activated()
    val throwing = object : SupportContactCore {
      override suspend fun requestContact(supportAddress: String): SupportAttempt = throw IllegalStateException("no network")
      override fun findPendingRequest(): Long? = null
    }
    assertEquals(SupportOutcome.FAILED, request(throwing).ensureRequested())
    assertNull(store.read()!!.supportRequestedAt)
  }

  @Test
  fun alreadyRequestedOrConnectedEndsIt() = runBlocking {
    activated()
    val core = FakeCore(mutableListOf(SupportOutcome.DONE))
    assertEquals(SupportOutcome.DONE, request(core).ensureRequested())
    assertNotNull(store.read()!!.supportRequestedAt)
    assertNull(request(core).ensureRequested())
  }

  @Test
  fun withoutARecordNothingIsSent() = runBlocking {
    val core = FakeCore(mutableListOf(SupportOutcome.SENT))
    assertNull(request(core).ensureRequested())
    assertTrue(core.addresses.isEmpty())
  }

  @Test
  fun twoStartsAtOnceSendOneRequest() = runBlocking {
    activated()
    val core = FakeCore(mutableListOf(SupportOutcome.SENT, SupportOutcome.SENT))
    core.gate = CompletableDeferred()
    val r = request(core)
    val first = async(Dispatchers.Default) { r.ensureRequested() }
    while (core.addresses.isEmpty()) delay(5)
    assertNull(r.ensureRequested(), "a second attempt while the first runs does nothing")
    core.gate!!.complete(Unit)
    assertEquals(SupportOutcome.SENT, first.await())
    assertEquals(1, core.addresses.size)
  }

  @Test
  fun theConnectionOfTheRequestIsKept() = runBlocking {
    activated()
    val core = FakeCore(mutableListOf(SupportOutcome.SENT), connectionId = 17L)
    assertEquals(SupportOutcome.SENT, request(core).ensureRequested())
    assertEquals(17L, store.read()!!.supportConnectionId)
    assertNull(request(core).ensureRequested())
    assertEquals(0, core.searches, "a known connection is not searched for")
  }

  @Test
  fun anEarlierRequestGetsItsConnectionFoundOnce() = runBlocking {
    // a record from Desktop 08: the request was sent, its connection not kept
    store.write(ActivationRecord.fromActivation(payload).withSupportRequested("2026-11-20T12:00:00Z"))
    val notFound = FakeCore(mutableListOf(), pending = null)
    assertNull(request(notFound).ensureRequested())
    assertNull(store.read()!!.supportConnectionId)
    val found = FakeCore(mutableListOf(), pending = 23L)
    assertNull(request(found).ensureRequested())
    assertEquals(23L, store.read()!!.supportConnectionId)
    assertTrue(found.addresses.isEmpty(), "nothing is sent")
    assertEquals("2026-11-20T12:00:00Z", store.read()!!.supportRequestedAt)
    assertNull(request(found).ensureRequested())
    assertEquals(1, found.searches, "once stored, never searched again")
  }

  @Test
  fun theRecordKeepsTheSupportStateThroughAnUpdate() {
    val record = ActivationRecord.fromActivation(payload).withSupportRequested("2026-11-21T12:00:00Z")
    store.write(record)
    assertEquals("2026-11-21T12:00:00Z", store.read()!!.supportRequestedAt)
  }
}
