package chat.simplex.common.simplego.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import chat.simplex.common.platform.*
import chat.simplex.common.simplego.ui.SgEasing
import chat.simplex.common.views.helpers.DatabaseUtils
import chat.simplex.common.views.helpers.toByteArrayFromBase64ForPassphrase
import chat.simplex.res.*
import dev.icerock.moko.resources.compose.painterResource
import dev.icerock.moko.resources.compose.stringResource
import javax.imageio.ImageIO

/**
 * SimpleGo: what the window shows (Briefing Desktop 17, section 3). Before the first unlock only the
 * calculator, and the messenger's screens ([content]) are not composed at all; an activated install
 * of an earlier build shows its code step; after the unlock the messenger, with the calculator over it
 * while the view is locked. The calculator fades and grows away (360 / 520 ms) while the messenger
 * comes in from 0.94, and back, as calculator-desktop-v2.dc.html draws it.
 */
@Composable
fun SimpleGoGate(content: @Composable () -> Unit) {
  val stage = DesktopDisguise.stage
  if (stage == StartStage.SET_CODE) {
    DesktopFirstStart.CodeStepView()
    return
  }
  val calculator = stage == StartStage.CALCULATOR || DesktopDisguise.viewLocked
  val reduced = ReducedMotion.enabled
  val alpha by animateFloatAsState(if (calculator) 1f else 0f, tween(if (reduced) 0 else 360, easing = SgEasing.Ease))
  val grow by animateFloatAsState(if (calculator) 1f else 0f, tween(if (reduced) 0 else 520, easing = SgEasing.Open))
  Box(Modifier.fillMaxSize()) {
    if (stage == StartStage.MESSENGER) {
      Box(
        Modifier.fillMaxSize().graphicsLayer {
          val s = 1f - 0.06f * grow
          scaleX = s
          scaleY = s
          this.alpha = 1f - alpha
        }
      ) { content() }
    }
    if (calculator || alpha > 0f) {
      LockedCalculator(
        DesktopDisguise.calculator,
        Modifier.graphicsLayer {
          this.alpha = alpha
          val s = 1.04f - 0.04f * grow
          scaleX = s
          scaleY = s
        }
      )
    }
  }
}

/** The window's and the taskbar's title: "Calculator" while the disguise is on, everywhere and always. */
@Composable
fun simpleGoWindowTitle(): String = if (DesktopDisguise.enabled) stringResource(MRdesktopMain.strings.sg_calc_title) else "SimpleGo"

/** The window's and the tray's icon: the phone calculator's launcher icon while the disguise is on. */
@Composable
fun simpleGoWindowIcon(): Painter =
  if (DesktopDisguise.enabled) remember { CalculatorIcon.painter() } else painterResource(MRdesktopMain.images.simplego_mark_small)

/** The launcher icon of the phone's calculator (AOSP, Apache-2.0), 192 x 192. */
object CalculatorIcon {
  const val RESOURCE = "simplego/calculator.png"

  fun bytes(): ByteArray = CalculatorIcon::class.java.classLoader.getResourceAsStream(RESOURCE)!!.use { it.readBytes() }

  fun painter(): Painter = BitmapPainter(ImageIO.read(bytes().inputStream()).toComposeImageBitmap())
}

/** The disguise's settings in the app's settings file. */
object DesktopDisguiseSettings : DisguisePrefs {
  const val DISGUISE = "SimpleGoCalculatorDisguise"
  const val CODE_INFO = "SimpleGoCalculatorCodeInfo"

  override var disguise: Boolean
    get() = settings.getBoolean(DISGUISE, true)
    set(value) = settings.putBoolean(DISGUISE, value)

  override var codeInfo: String?
    get() = settings.getStringOrNull(CODE_INFO)
    set(value) = if (value == null) settings.remove(CODE_INFO) else settings.putString(CODE_INFO, value)
}

/**
 * What an install of an earlier build keeps unencrypted: the database passphrase in
 * settings.properties (upstream's no-op cryptor) and activation.json. The migration seals both
 * under K and so replaces the plain copies.
 */
object DesktopLegacyData : LegacyData {
  private val items get() = listOf(DatabaseUtils.ksDatabasePassword, DatabaseUtils.ksAppPassword, DatabaseUtils.ksSelfDestructPassword)

  private fun DatabaseUtils.KeyStoreItem.plain(): Boolean {
    val data = passphrase.get()?.let(::decode) ?: return false
    val iv = initVector.get()?.let(::decode) ?: return false
    return isLegacyPlain(data, iv)
  }

  private fun decode(s: String): ByteArray? = try {
    s.toByteArrayFromBase64ForPassphrase()
  } catch (e: IllegalArgumentException) {
    null
  }

  override fun needsMigration(): Boolean = items.any { it.plain() } || DesktopActivationStore.inDataFolder().isLegacyPlain()

  override fun migrate() {
    for (item in items) {
      if (!item.plain()) continue
      // read through upstream's keystore item (the plain value of the no-op cryptor), written back sealed
      val value = item.get() ?: continue
      item.set(value)
    }
    DesktopActivationStore.inDataFolder().sealLegacy()
    Log.i(TAG, "Data key: the plain values of an earlier build are sealed")
  }

  override fun activated(): Boolean = DesktopActivationStore.inDataFolder().exists()
}
