package chat.simplex.app.setup

import android.app.Activity
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import chat.simplex.app.R
import chat.simplex.app.setup.SetupSession.CalculatorStep

/**
 * The display of the calculator in setup mode, as in CodeEingabe.dc.html and
 * CodeBestaetigen.dc.html. In the hook areas of the calculator (FormulaHook.updateViews):
 * above its own display, from below the status bar, the row with the close button and the
 * language switch and the gold-bordered step card; between its display and the keypad the
 * strength bar (step 1) or the note that the first code is not shown (step 2). The formula
 * and the keypad stay the calculator's own. Outside setup mode both areas are hidden and the
 * calculator looks as always.
 *
 * Insets: the calculator draws edge to edge where Android enforces it (target SDK 36 on
 * Android 16 and later). In setup mode the header starts below the status bar inset, the
 * main layout gets the navigation bar inset as bottom padding in the colour of the keypad,
 * and the status bar icons are dark on the white display. Where the calculator is not edge
 * to edge, the insets it receives are 0 and nothing changes. All restored outside setup mode.
 */
class SetupCalculatorDisplay(private val onClose: () -> Unit) {
  private val step = mutableStateOf(CalculatorStep.NONE)
  private val strength = mutableStateOf(CodeStrength.NONE)

  /** Called on the main thread by the hook, for the calculator [activity] in front. */
  fun update(activity: Activity, header: ViewGroup, footer: ViewGroup, display: View, step: CalculatorStep, strength: CodeStrength) {
    this.step.value = step
    this.strength.value = strength
    val setupMode = step != CalculatorStep.NONE
    if (setupMode && header.childCount == 0) {
      installOwners(activity)
      header.addView(composeView(activity) { Header() })
      footer.addView(composeView(activity) { Footer() })
      (header.parent as? ViewGroup)?.let { installInsets(activity, header, it, display) }
    }
    val state = header.tag as? ModeState ?: return
    if (state.setupMode == setupMode) return
    state.setupMode = setupMode
    header.visibility = if (setupMode) View.VISIBLE else View.GONE
    footer.visibility = if (setupMode) View.VISIBLE else View.GONE
    state.apply(activity)
  }

  // [main] is the calculator's main layout, the parent of the hook areas
  private fun installInsets(activity: Activity, header: View, main: ViewGroup, display: View) {
    val state = ModeState(main, display)
    header.tag = state
    ViewCompat.setOnApplyWindowInsetsListener(main) { _, insets ->
      state.statusBarTop = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
      state.navigationBarBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      if (state.setupMode) state.apply(activity)
      insets
    }
    ViewCompat.requestApplyInsets(main)
  }

  /** What setup mode changes in the calculator's own views, and their values before. */
  private class ModeState(val main: ViewGroup, val display: View) {
    var setupMode = false
    var statusBarTop = 0
    var navigationBarBottom = 0
    private val paddingBottom = main.paddingBottom
    private val background: Drawable? = main.background
    private val displayElevation = display.elevation
    private var lightStatusBar: Boolean? = null

    fun apply(activity: Activity) {
      val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
      if (setupMode) {
        main.setPadding(main.paddingLeft, main.paddingTop, main.paddingRight, navigationBarBottom)
        main.setBackgroundColor(ContextCompat.getColor(activity, com.android.calculator2.R.color.pad_numeric_background_color))
        // The white display continues into the keypad without the display's shadow
        display.elevation = 0f
        if (statusBarTop > 0) {
          if (lightStatusBar == null) lightStatusBar = controller.isAppearanceLightStatusBars
          controller.isAppearanceLightStatusBars = true
        }
      } else {
        main.setPadding(main.paddingLeft, main.paddingTop, main.paddingRight, paddingBottom)
        main.background = background
        display.elevation = displayElevation
        lightStatusBar?.let { controller.isAppearanceLightStatusBars = it }
        lightStatusBar = null
      }
    }
  }

  @Composable
  private fun Header() {
    val step = step.value
    Column(
      Modifier
        .fillMaxWidth()
        .background(SetupColors.LightBackground)
        .padding(start = 20.dp, end = 20.dp, top = setupTopPadding(), bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      SetupTopRow(left = { RoundButton(SetupIcons.Close, setupString(R.string.setup_close), light = true, onClose) }, light = true)
      Column(
        Modifier
          .fillMaxWidth()
          .background(SetupColors.LightCard, RoundedCornerShape(20.dp))
          .border(1.5.dp, SetupColors.Gold, RoundedCornerShape(20.dp))
          .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        val confirm = step == CalculatorStep.CONFIRM
        Box(Modifier.background(SetupColors.Gold, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
          Text(setupString(R.string.setup_step, if (confirm) 2 else 1), style = setupTextStyle(12, SetupColors.OnGold, FontWeight.SemiBold))
        }
        Text(
          setupString(if (confirm) R.string.setup_calc_confirm_title else R.string.setup_calc_set_title),
          style = setupTextStyle(22, SetupColors.LightText, FontWeight.SemiBold, family = SetupHeadingFont)
        )
        Text(
          setupString(if (confirm) R.string.setup_calc_confirm_text else R.string.setup_calc_set_text),
          style = setupTextStyle(15, SetupColors.LightCardText, lineHeight = 1.4f)
        )
      }
    }
  }

  @Composable
  private fun Footer() {
    Box(
      Modifier
        .fillMaxWidth()
        .background(SetupColors.LightBackground)
        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp)
    ) {
      if (step.value == CalculatorStep.CONFIRM) FirstCodeHidden() else Strength(strength.value)
    }
  }

  @Composable
  private fun Strength(strength: CodeStrength) {
    val weak = strength == CodeStrength.WEAK
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      StrengthBar(strength.bar, if (weak) SetupColors.LightWarning else SetupColors.Gold, SetupColors.LightBarEmpty)
      val level = when (strength) {
        CodeStrength.NONE, CodeStrength.WEAK -> R.string.setup_strength_weak
        CodeStrength.MEDIUM -> R.string.setup_strength_medium
        CodeStrength.STRONG -> R.string.setup_strength_strong
      }
      val label = buildAnnotatedString {
        append(setupString(R.string.setup_strength_label))
        append(" ")
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = if (weak) SetupColors.LightWarning else SetupColors.LightGoldText)) {
          append(setupString(level))
        }
      }
      // Until the formula can be rated the line keeps its place but shows nothing
      Text(
        label,
        Modifier.fillMaxWidth().alpha(if (strength == CodeStrength.NONE) 0f else 1f),
        style = setupTextStyle(14, SetupColors.LightSecondary)
      )
    }
  }

  @Composable
  private fun FirstCodeHidden() {
    Row(
      Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically
    ) {
      SetupIconView(SetupIcons.LockBold, 18.dp, SetupColors.LightGoldIcon)
      Text(
        setupString(R.string.setup_calc_first_hidden),
        Modifier.weight(1f, fill = false),
        style = setupTextStyle(14, SetupColors.LightSecondary)
      )
    }
  }
}

private fun composeView(activity: Activity, content: @Composable () -> Unit): ComposeView =
  ComposeView(activity).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    setContent { SetupLocale(content) }
  }

/**
 * Compose looks for the lifecycle, view model store and saved state owners from the root view
 * of the window up (the calculator's DragLayout), also for the recomposer of the window. The
 * calculator is a plain Activity without them, so its decor view gets its own, before the
 * first ComposeView is attached. They stay resumed until the decor view is detached, when the
 * activity is destroyed.
 */
private fun installOwners(activity: Activity) {
  val decor = activity.window.decorView
  if (decor.findViewTreeLifecycleOwner() != null) return
  val owner = WindowOwner()
  decor.setViewTreeLifecycleOwner(owner)
  decor.setViewTreeViewModelStoreOwner(owner)
  decor.setViewTreeSavedStateRegistryOwner(owner)
  decor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
    override fun onViewAttachedToWindow(v: View) {}
    override fun onViewDetachedFromWindow(v: View) = owner.destroy()
  })
}

private class WindowOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
  private val registry = LifecycleRegistry(this)
  private val savedState = SavedStateRegistryController.create(this)

  override val lifecycle: Lifecycle get() = registry
  override val viewModelStore = ViewModelStore()
  override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

  init {
    savedState.performRestore(null)
    registry.currentState = Lifecycle.State.RESUMED
  }

  fun destroy() {
    registry.currentState = Lifecycle.State.DESTROYED
    viewModelStore.clear()
  }
}
