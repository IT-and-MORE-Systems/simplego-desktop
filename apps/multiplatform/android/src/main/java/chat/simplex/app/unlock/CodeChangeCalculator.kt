package chat.simplex.app.unlock

import com.android.calculator2.Calculator

/**
 * The calculator of the code change of the settings: the calculator of the module with the
 * standard launch mode. Calculator itself is singleTask, the root of the app task: starting it
 * from the messenger would bring the root to the front and close the messenger above it. This
 * one opens on top of the messenger and is finished at the end of the flow ([CodeChange]).
 */
class CodeChangeCalculator : Calculator()
