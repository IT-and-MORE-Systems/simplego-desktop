package chat.simplex.common.simplego.desktop

import chat.simplex.common.simplego.activation.Argon2idKdf
import chat.simplex.common.simplego.activation.BouncyCastleArgon2idKdf
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.security.MessageDigest
import kotlin.test.*

/** A fast stand-in for Argon2id: the wrap logic is the same, the cost is not (the real KDF has its own test). */
internal object FastKdf : Argon2idKdf {
  override fun derive(password: ByteArray, salt: ByteArray, memoryKib: Int, iterations: Int, parallelism: Int, outputLength: Int): ByteArray {
    val d = MessageDigest.getInstance("SHA-256")
    d.update(salt)
    d.update(password)
    d.update("$memoryKib/$iterations/$parallelism".toByteArray())
    return d.digest().copyOf(outputLength)
  }
}

internal class MemoryPrefs(override var disguise: Boolean = false, override var codeInfo: String? = null) : DisguisePrefs

internal class FakeLegacy(var plain: Boolean = false, var activatedInstall: Boolean = false) : LegacyData {
  var migrations = 0
  override fun needsMigration() = plain
  override fun migrate() {
    migrations++
    plain = false
  }
  override fun activated() = activatedInstall
}

class DataKeyTest {
  private val dir: File = Files.createTempDirectory("datakey").toFile()
  private val code = "123456+654321"
  private val other = "654321-123456"

  private fun store() = DataKeyStore(dir, FastKdf)

  @AfterTest
  fun cleanup() {
    DataKey.forget()
    dir.deleteRecursively()
  }

  @Test
  fun sealsAndOpensUnderK() {
    val k = DataKeyCrypto.randomKey()
    val sealed = DataKeyCrypto.seal(k, "activation.json", "hello".toByteArray())
    assertTrue(DataKeyCrypto.isSealed(sealed))
    assertEquals("hello", String(DataKeyCrypto.open(k, "activation.json", sealed)!!))
    // another purpose, another key or a changed byte does not open
    assertNull(DataKeyCrypto.open(k, "settings/databasePassword", sealed))
    assertNull(DataKeyCrypto.open(DataKeyCrypto.randomKey(), "activation.json", sealed))
    val changed = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
    assertNull(DataKeyCrypto.open(k, "activation.json", changed))
    // a fresh nonce for every write
    assertFalse(sealed.contentEquals(DataKeyCrypto.seal(k, "activation.json", "hello".toByteArray())))
  }

  @Test
  fun nothingOpensBeforeTheUnlock() {
    DataKey.forget()
    assertFalse(DataKey.unlocked)
    assertFailsWith<IllegalStateException> { DataKey.seal("x", byteArrayOf(1)) }
    val k = DataKeyCrypto.randomKey()
    val sealed = DataKeyCrypto.seal(k, "x", byteArrayOf(1))
    assertNull(DataKey.open("x", sealed))
    DataKey.use(k)
    assertContentEquals(byteArrayOf(1), DataKey.open("x", sealed))
  }

  @Test
  fun wrapsUnderTheCodeAndRefusesAWrongOne() {
    val s = store()
    val k = s.create()
    s.addCodeWrap(k, code)
    s.removeWraps(DataKeyStore.KIND_PLAIN)
    val text = s.file.readText()
    assertFalse(text.contains("123456"))
    assertFalse(text.contains("\"plain\""))
    assertContentEquals(k, s.unlock(code))
    assertNull(s.unlock(other))
    assertNull(s.unlock("123456*654321"))
    assertNull(s.openPlain())
  }

  @Test
  fun theFileHasTheProposedFormat() {
    val s = DataKeyStore(dir, BouncyCastleArgon2idKdf)
    val k = s.create()
    s.addCodeWrap(k, code)
    s.removeWraps(DataKeyStore.KIND_PLAIN)
    val stored = s.read()!!
    assertEquals(1, stored.version)
    val w = stored.wraps.single()
    assertEquals("code", w.kind)
    assertEquals("argon2id", w.kdf)
    // the phone's Argon2id parameters
    assertEquals(65536, w.m)
    assertEquals(3, w.t)
    assertEquals(1, w.p)
    assertEquals(16, java.util.Base64.getDecoder().decode(w.salt).size)
    assertEquals(12, java.util.Base64.getDecoder().decode(w.nonce).size)
    assertEquals(48, java.util.Base64.getDecoder().decode(w.ct).size)
    assertContentEquals(k, s.unlock(code))
  }

  @Test
  fun theFileIsOwnerOnly() {
    val s = store()
    s.create()
    if ("posix" !in java.nio.file.FileSystems.getDefault().supportedFileAttributeViews()) return
    assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), Files.getPosixFilePermissions(s.file.toPath()))
  }

  @Test
  fun aNewInstallGetsAPlainKeyAndProtectionModeOff() {
    val prefs = MemoryPrefs()
    val stage = DataKeyStart(store(), prefs, FakeLegacy()).decide()
    // not activated yet: the activation runs, protection mode is the user's choice there
    assertEquals(StartStage.MESSENGER, stage)
    assertFalse(prefs.disguise, "protection mode is off by default")
    assertTrue(DataKey.unlocked)
    assertNotNull(store().openPlain())
  }

  @Test
  fun anInstallActivatedBeforeIsMigratedAndAsksNothing() {
    // a B15 install: plain values, activated, no data key yet
    val legacy = FakeLegacy(plain = true, activatedInstall = true)
    val prefs = MemoryPrefs()
    assertEquals(StartStage.MESSENGER, DataKeyStart(store(), prefs, legacy).decide(), "no code step at the start")
    assertEquals(1, legacy.migrations)
    assertFalse(prefs.disguise)
    assertNotNull(store().openPlain())
    // the same at the next start
    DataKey.forget()
    assertEquals(StartStage.MESSENGER, DataKeyStart(store(), prefs, legacy).decide())
    assertTrue(DataKey.unlocked)
  }

  @Test
  fun aSettingOnWithoutACodeIsSetBackToOff() {
    // B17 stored "on" without a code where its code step was never finished
    val prefs = MemoryPrefs(disguise = true)
    store().create()
    assertEquals(StartStage.MESSENGER, DataKeyStart(store(), prefs, FakeLegacy(activatedInstall = true)).decide())
    assertFalse(prefs.disguise)
  }

  @Test
  fun aB17InstallWithACodeKeepsIt() {
    val prefs = MemoryPrefs()
    val k = store().create()
    DataKey.use(k)
    DisguiseKeys(store(), prefs).setCode(code)
    DataKey.forget()
    // the setting as B17 wrote it, and also when it reads off (the new default): the code wrap decides
    for (setting in listOf(true, false)) {
      prefs.disguise = setting
      assertEquals(StartStage.CALCULATOR, DataKeyStart(store(), prefs, FakeLegacy(activatedInstall = true)).decide())
      assertTrue(prefs.disguise, "the calculator stays on")
      assertFalse(DataKey.unlocked)
    }
    assertTrue(DisguiseKeys(store(), prefs).unlock(code))
  }

  @Test
  fun aMigrationThatStoppedHalfWayFinishes() {
    val legacy = FakeLegacy(plain = true)
    // the key was created, then the app stopped before the values were sealed
    store().create()
    assertEquals(StartStage.MESSENGER, DataKeyStart(store(), MemoryPrefs(), legacy).decide())
    assertEquals(1, legacy.migrations)
  }

  @Test
  fun theDisguiseOffStartsTheMessenger() {
    val prefs = MemoryPrefs(disguise = false)
    store().create()
    assertEquals(StartStage.MESSENGER, DataKeyStart(store(), prefs, FakeLegacy(activatedInstall = true)).decide())
  }

  @Test
  fun switchingOffAndOnAgain() {
    val prefs = MemoryPrefs()
    val k = store().create()
    DataKey.use(k)
    val keys = DisguiseKeys(store(), prefs)
    keys.setCode(code)
    assertTrue(keys.hasCode())
    assertFalse(keys.switchOff(other))
    assertTrue(keys.hasCode())
    assertTrue(keys.switchOff(code))
    assertFalse(prefs.disguise)
    assertFalse(keys.hasCode())
    assertContentEquals(k, store().openPlain())
    keys.setCode(other)
    assertTrue(prefs.disguise)
    assertNull(store().openPlain())
    assertContentEquals(k, store().unlock(other))
    assertNull(store().unlock(code))
  }

  @Test
  fun aCrashBetweenTheTwoWritesOfSwitchingOnLeavesAFileThatOpens() {
    val prefs = MemoryPrefs(disguise = false)
    val k = store().create()
    // step 1 of switching on written, the setting not yet: the switch did not happen
    store().addCodeWrap(k, code)
    assertEquals(StartStage.MESSENGER, DataKeyStart(store(), prefs, FakeLegacy(activatedInstall = true)).decide())
    assertFalse(store().read()!!.hasCode)
    assertContentEquals(k, DataKey.copy())
    // step 1 and the setting written, step 2 not: the switch finishes
    DataKey.forget()
    store().addCodeWrap(k, code)
    prefs.disguise = true
    assertEquals(StartStage.CALCULATOR, DataKeyStart(store(), prefs, FakeLegacy(activatedInstall = true)).decide())
    assertFalse(store().read()!!.hasPlain)
    assertContentEquals(k, store().unlock(code))
  }

  @Test
  fun aCrashBetweenTheTwoWritesOfSwitchingOffLeavesAFileThatOpens() {
    // switching on wrote the setting "on"
    val prefs = MemoryPrefs(disguise = true)
    val k = store().create()
    store().addCodeWrap(k, code)
    store().removeWraps(DataKeyStore.KIND_PLAIN)
    // step 1 of switching off written, the setting not yet: still on
    store().addPlainWrap(k)
    assertEquals(StartStage.CALCULATOR, DataKeyStart(store(), prefs, FakeLegacy(activatedInstall = true)).decide())
    assertNull(store().openPlain())
    assertContentEquals(k, store().unlock(code))
    // step 1 and the setting written: off
    store().addPlainWrap(k)
    prefs.disguise = false
    assertEquals(StartStage.MESSENGER, DataKeyStart(store(), prefs, FakeLegacy(activatedInstall = true)).decide())
    assertFalse(store().read()!!.hasCode)
  }

  @Test
  fun theLastWrapIsNeverRemoved() {
    store().create()
    assertFailsWith<DataKeyException> { store().removeWraps(DataKeyStore.KIND_PLAIN) }
    assertNotNull(store().openPlain())
  }

  @Test
  fun aNewCodeReplacesTheOldOne() {
    val prefs = MemoryPrefs()
    val k = store().create()
    DataKey.use(k)
    val keys = DisguiseKeys(store(), prefs, now = { 1_764_028_800L })
    keys.setCode(code)
    keys.changeCode("48+73")
    assertNull(store().unlock(code))
    assertContentEquals(k, store().unlock("48+73"))
    assertEquals(1, store().read()!!.wraps.size)
    // the date and the digits are sealed under K
    assertEquals(CodeInfo(1_764_028_800L, 2, 2), keys.info())
    assertFalse(prefs.codeInfo!!.contains("48"))
    DataKey.forget()
    assertNull(keys.info())
  }

  @Test
  fun anUnreadableFileShowsTheCalculatorAndOpensNothing() {
    store().file.writeText("{ not json")
    assertEquals(StartStage.CALCULATOR, DataKeyStart(store(), MemoryPrefs(), FakeLegacy()).decide())
    assertFalse(DataKey.unlocked)
  }

  @Test
  fun noNotificationWhileTheCalculatorShows() {
    assertFalse(DisguiseRules.notificationsAllowed(StartStage.CALCULATOR, false))
    assertFalse(DisguiseRules.notificationsAllowed(StartStage.MESSENGER, true))
    assertTrue(DisguiseRules.notificationsAllowed(StartStage.MESSENGER, false))
  }
}
