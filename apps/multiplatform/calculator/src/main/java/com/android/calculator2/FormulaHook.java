/*
 * Added for SENTINEL X: hook that lets the app act on the formula without
 * changing how the calculator calculates.
 */

package com.android.calculator2;

import android.app.Activity;

/**
 * Receives the formula text from the calculator. All methods are called on the UI thread.
 * The separators are the characters the formula display uses for digit grouping and for
 * the decimal point in the current locale.
 */
public interface FormulaHook {
    /**
     * The displayed formula changed.
     */
    void onFormulaChanged(String formula, char groupingSeparator, char decimalSeparator);

    /**
     * "=" was pressed for a formula that the calculator would evaluate.
     * Return true to consume it: the calculator then clears the formula without evaluating
     * it and without adding it to the history.
     */
    boolean onEquals(Activity activity, String formula, char groupingSeparator,
            char decimalSeparator);

    /**
     * Holds the hook that the app installs at startup.
     */
    final class Registry {
        private static volatile FormulaHook sHook;

        private Registry() {
        }

        public static void set(FormulaHook hook) {
            sHook = hook;
        }

        static FormulaHook get() {
            return sHook;
        }
    }
}
