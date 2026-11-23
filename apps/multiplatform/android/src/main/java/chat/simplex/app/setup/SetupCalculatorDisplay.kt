package chat.simplex.app.setup

import android.app.Activity
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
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
import com.android.calculator2.R as CalcR

/**
 * The display of the calculator in setup mode, as in CodeEingabe.dc.html and
 * CodeBestaetigen.dc.html. In the hook areas of the calculator (FormulaHook.updateViews):
 * above its own display, from below the status bar, the row with the close button and the
 * language switch and the gold-bordered step card; between its display and the keypad the
 * strength bar (step 1) or the note that the first code is not shown (step 2). The formula
 * and the keypad stay the calculator's own. Outside setup mode both areas are hidden and the
 * calculator looks as always.
 *
 * Keypad: the number and operator keys keep exactly the height they have outside setup mode.
 * As in CodeEingabe.dc.html and CodeBestaetigen.dc.html, setup mode shows neither the advanced
 * row (where it is stacked above the number pad, on tall screens) nor the calculator's toolbar
 * (DEG/RAD, overflow) nor its result line, and the formula sits at the bottom of the display;
 * the keypad gets the height the weights of the main layout give it outside setup mode, and the
 * display takes the rest, so header and footer take their space from the display area.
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
  private val change = mutableStateOf(false)

  /**
   * Called on the main thread by the hook, for the calculator [activity] in front. [changeMode]:
   * the calculator of the code change of the settings (CodeChangeDisplay.kt), in the same setup
   * mode of the calculator's views, with its own header, footer and weak-code sheet.
   */
  fun update(activity: Activity, header: ViewGroup, footer: ViewGroup, display: View, step: CalculatorStep, strength: CodeStrength, changeMode: Boolean = false) {
    this.step.value = step
    this.strength.value = strength
    this.change.value = changeMode
    val setupMode = step != CalculatorStep.NONE || changeMode
    if (setupMode && header.childCount == 0) {
      installOwners(activity)
      header.addView(composeView(activity) { Header() })
      footer.addView(composeView(activity) { Footer() })
      (header.parent as? ViewGroup)?.let { installInsets(activity, header, it, display) }
    }
    if (changeMode) installWeakSheet(activity)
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

    // The children of the main layout that share its height by weight outside setup mode: the
    // advanced pad where it is stacked above the number pad, and the child that holds the
    // number pad (its row, or the pager of the pads on smaller screens)
    private val advanced: View? = main.findViewById<View>(CalcR.id.pad_advanced)?.takeIf { it.parent === main }
    private val keypad: View? = generateSequence(main.findViewById<View>(CalcR.id.pad_numeric)) { it.parent as? View }
      .firstOrNull { it.parent === main }
    private val keypadParams = (keypad?.layoutParams as? LinearLayout.LayoutParams)?.let { LinearLayout.LayoutParams(it) }
    private val displayParams = (display.layoutParams as? LinearLayout.LayoutParams)?.let { LinearLayout.LayoutParams(it) }
    private val toolbar: View? = display.findViewById(CalcR.id.toolbar)
    private val toolbarHeight = toolbar?.layoutParams?.height ?: 0
    private val result: View? = display.findViewById(CalcR.id.result)
    private val resultHeight = result?.layoutParams?.height ?: 0
    private val displayGravity = (display as? LinearLayout)?.gravity

    init {
      main.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        if (setupMode && updateKeypadHeight()) main.post { keypad?.requestLayout() }
      }
    }

    fun apply(activity: Activity) {
      val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
      if (setupMode) {
        main.setPadding(main.paddingLeft, main.paddingTop, main.paddingRight, navigationBarBottom)
        main.setBackgroundColor(ContextCompat.getColor(activity, com.android.calculator2.R.color.pad_numeric_background_color))
        // The white display continues into the keypad without the display's shadow
        display.elevation = 0f
        if (keypad != null && keypadParams != null && displayParams != null && toolbar != null && result != null) {
          toolbar.layoutParams = toolbar.layoutParams.apply { height = 0 }
          result.layoutParams = result.layoutParams.apply { height = 0 }
          (display as? LinearLayout)?.gravity = Gravity.BOTTOM
          advanced?.visibility = View.GONE
          display.layoutParams = LinearLayout.LayoutParams(displayParams).apply { height = 0; weight = 1f }
          if (updateKeypadHeight()) keypad.requestLayout()
        }
        if (statusBarTop > 0) {
          if (lightStatusBar == null) lightStatusBar = controller.isAppearanceLightStatusBars
          controller.isAppearanceLightStatusBars = true
        }
      } else {
        main.setPadding(main.paddingLeft, main.paddingTop, main.paddingRight, paddingBottom)
        main.background = background
        display.elevation = displayElevation
        if (keypad != null && keypadParams != null && displayParams != null && toolbar != null && result != null) {
          toolbar.layoutParams = toolbar.layoutParams.apply { height = toolbarHeight }
          result.layoutParams = result.layoutParams.apply { height = resultHeight }
          displayGravity?.let { (display as? LinearLayout)?.gravity = it }
          advanced?.visibility = View.VISIBLE
          display.layoutParams = LinearLayout.LayoutParams(displayParams)
          keypad.layoutParams = LinearLayout.LayoutParams(keypadParams)
        }
        lightStatusBar?.let { controller.isAppearanceLightStatusBars = it }
        lightStatusBar = null
      }
    }

    /**
     * Sets the keypad row to the height LinearLayout gives it outside setup mode, computed as
     * LinearLayout distributes the height left by the display among the weighted children.
     * Returns whether the height changed; nothing before the main layout has its size.
     */
    fun updateKeypadHeight(): Boolean {
      val keypad = keypad ?: return false
      val keypadParams = keypadParams ?: return false
      val height = main.height - main.paddingTop - main.paddingBottom
      val width = main.width - main.paddingLeft - main.paddingRight
      if (height <= 0 || width <= 0) return false
      // The display outside setup mode: as now, plus its toolbar, its single line result (the
      // minimum height the result sets itself) and the status bar padding the calculator gives
      // it there
      display.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
      val resultLine = result?.minimumHeight ?: 0
      var excess = height - (display.measuredHeight + toolbarHeight + resultLine + statusBarTop)
      val weighted = (0 until main.childCount).map { main.getChildAt(it) }.mapNotNull { child ->
        when (child) {
          keypad -> child to keypadParams.weight
          advanced -> child to (child.layoutParams as LinearLayout.LayoutParams).weight
          else -> null
        }
      }
      var weights = weighted.sumOf { it.second.toDouble() }.toFloat()
      var keypadHeight = 0
      for ((child, weight) in weighted) {
        if (weight <= 0f) continue
        val share = (weight * excess / weights).toInt()
        excess -= share
        weights -= weight
        if (child === keypad) keypadHeight = share + keypadParams.height.coerceAtLeast(0)
      }
      if (keypadHeight <= 0) return false
      val current = keypad.layoutParams as LinearLayout.LayoutParams
      if (current.height == keypadHeight && current.weight == 0f) return false
      keypad.layoutParams = LinearLayout.LayoutParams(current).apply { this.height = keypadHeight; weight = 0f }
      return true
    }
  }

  // The weak-code sheet of the code change, over the whole calculator; empty unless it asks
  private fun installWeakSheet(activity: Activity) {
    val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
    if (content.findViewWithTag<View>(WEAK_SHEET_TAG) != null) return
    content.addView(composeView(activity) { if (change.value) CodeChangeWeakSheet() }.apply { tag = WEAK_SHEET_TAG })
  }

  @Composable
  private fun Header() {
    if (change.value) {
      CodeChangeHeader()
      return
    }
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
    if (change.value) {
      CodeChangeFooter(strength.value) { Strength(it) }
      return
    }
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

private const val WEAK_SHEET_TAG = "simplego_code_change_weak_sheet"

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
