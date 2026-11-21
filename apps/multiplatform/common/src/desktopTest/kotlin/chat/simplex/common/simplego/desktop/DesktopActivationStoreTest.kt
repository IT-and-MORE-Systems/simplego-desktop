package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.*
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*

class DesktopActivationStoreTest {
  private val dir: File = Files.createTempDirectory("simplego-store-test").toFile()

  @AfterTest
  fun cleanUp() {
    dir.deleteRecursively()
  }

  private fun vector(name: String) = SxactVectors.all.single { it.name == name }

  private fun desktopActivation(): ActivationPayload {
    val v = vector("activation-desktop")
    return assertSuccess(ActivationImport.importActivation(v.bytes, v.trustedKeys, v.code!!, DeviceClass.DESKTOP))
  }

  private val posix = "posix" in FileSystems.getDefault().supportedFileAttributeViews()

  @Test
  fun noRecordBeforeTheFirstActivation() {
    assertNull(DesktopActivationStore(dir).read())
    assertNull(DesktopActivationStore(File(dir, "missing")).read())
  }

  @Test
  fun anActivationRoundTrips() {
    val payload = desktopActivation()
    val store = DesktopActivationStore(dir)
    store.write(ActivationRecord.fromActivation(payload))
    val r = assertNotNull(store.read())
    assertEquals("TEST-CUSTOMER-0001", r.customerRef)
    assertEquals(DeviceClass.DESKTOP, r.deviceClass)
    assertEquals(NetworkMode.TOR_REQUIRED, r.networkMode)
    assertEquals(0, r.lastSequence)
    assertEquals(payload.updateKey()!!.toHex(), r.updateKey().toHex())
    assertEquals(payload.smpServers, r.configuration.smpServers)
    assertEquals(payload.xftpServers, r.configuration.xftpServers)
    assertEquals(payload.supportAddress, r.configuration.supportAddress)
    assertEquals(NetworkMode.TOR_REQUIRED, r.configuration.networkMode)
    assertEquals(listOf(ImportedFile(payload.fileId, ActivationFileKind.ACTIVATION, payload.issuedAt)), r.imports)
    // the stored state opens the desktop update of the vectors
    val update = vector("update-desktop")
    val u = assertSuccess(ActivationImport.importUpdate(update.bytes, update.trustedKeys, r.installation()))
    assertEquals(2, u.sequence)
  }

  @Test
  fun theFileIsTheOwnersOnlyAndWrittenWholeAtOnce() {
    val store = DesktopActivationStore(dir)
    store.write(ActivationRecord.fromActivation(desktopActivation()))
    store.write(ActivationRecord.fromActivation(desktopActivation()))
    assertEquals(listOf(DesktopActivationStore.FILE_NAME), dir.list()!!.toList(), "no temporary file is left")
    if (posix) {
      assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(store.file.toPath())))
    }
  }

  @Test
  fun aRotatingUpdateReplacesTheKeyAndTheRecordOfEveryFileIsKept() {
    val activation = vector("activation-phone")
    val a = assertSuccess(ActivationImport.importActivation(activation.bytes, activation.trustedKeys, activation.code!!, DeviceClass.PHONE))
    var record = ActivationRecord.fromActivation(a)
    val first = vector("update-phone")
    record = record.withUpdate(assertSuccess(ActivationImport.importUpdate(first.bytes, first.trustedKeys, record.installation())))
    assertEquals(1, record.lastSequence)
    assertEquals(a.updateKey()!!.toHex(), record.updateKey().toHex(), "an update without a new key keeps the key")
    val rotate = vector("update-phone-rotate-key")
    val u3 = assertSuccess(ActivationImport.importUpdate(rotate.bytes, rotate.trustedKeys, record.installation()))
    val summary = summariseUpdate(record.configuration, u3)
    assertTrue(summary.networkModeLessStrict)
    record = record.withUpdate(u3)
    assertEquals(3, record.lastSequence)
    assertEquals(NetworkMode.TOR_OPTIONAL, record.networkMode)
    assertEquals(u3.updateKey()!!.toHex(), record.updateKey().toHex())
    assertEquals(listOf("activation", "update", "update"), record.imports.map { it.kind.json })

    val store = DesktopActivationStore(dir)
    store.write(record)
    val text = store.file.readText()
    // the earlier key is not kept
    assertNotContains(text, a.updateKey()!!.toHex())
    assertNotContains(text, "update_keys")
    val back = assertNotNull(store.read())
    assertEquals(record.updateKey().toHex(), back.updateKey().toHex())
    assertEquals(record.imports, back.imports)
    assertEquals(NetworkMode.TOR_OPTIONAL, back.configuration.networkMode)
    assertEquals(listOf(u3.updateKey()!!.toHex()), back.installation().updateKeys.map { it.toHex() })
    // an update under the replaced key is not accepted any more
    val old = vector("update-phone-sequence-3")
    assertRefused(RefusalReason.WRONG_UPDATE_KEY, ActivationImport.importUpdate(old.bytes, old.trustedKeys, back.installation()))
  }

  @Test
  fun aBrokenFileIsRefusedWithoutItsContent() {
    val store = DesktopActivationStore(dir)
    store.write(ActivationRecord.fromActivation(desktopActivation()))
    val text = store.file.readText()
    val cases = listOf(
      "{", "[]", text.replace("\"desktop\"", "\"tablet\""), text.replace("\"tor_required\"", "\"tor\""),
      text.replace("\"format\": 1", "\"format\": 2"), text.replace(Regex("\"key\": \"([0-9a-f])"), "\"key\": \"X"),
      text.replace(Regex("\"id\": \"([0-9a-f])"), "\"id\": \"0"),
    )
    for (broken in cases) {
      store.file.writeText(broken)
      val e = assertFailsWith<ActivationStoreException> { store.read() }
      assertNotContains(e.message!!, "TEST-ONLY")
    }
  }

  @Test
  fun theRecordShowsNoSecret() {
    val payload = desktopActivation()
    val record = ActivationRecord.fromActivation(payload)
    val text = record.toString() + record.configuration.toString() + record.installation().toString()
    for (secret in listOf(payload.updateKey()!!.toHex(), "TEST-ONLY-PASSWORD", payload.smpServers.single(), payload.supportAddress)) {
      assertNotContains(text, secret)
    }
  }
}
