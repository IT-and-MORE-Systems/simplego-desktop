/*
 * Added for SENTINEL X: hook that lets the app act on the formula without
 * changing how the calculator calculates.
 */

package com.android.calculator2;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

/**
 * Receives the formula text from the calculator. All methods are called on the UI thread and
 * must return immediately. The separators are the characters the formula display uses for digit
 * grouping and for the decimal point in the current locale.
 */
public interface FormulaHook {
    /** Evaluate the formula as usual. */
    int EVALUATE = 0;
    /** Clear the formula without evaluating it and without adding it to the history. */
    int CONSUMED = 1;
    /**
     * Decided later through the {@link EqualsCallback}; until then the formula stays unchanged
     * and the calculator stays responsive.
     */
    int PENDING = 2;

    /**
     * The displayed formula changed.
     */
    void onFormulaChanged(String formula, char groupingSeparator, char decimalSeparator);

    /**
     * "=" was pressed for a formula that the calculator would evaluate.
     * Return {@link #EVALUATE}, {@link #CONSUMED} or {@link #PENDING}. After PENDING the hook
     * calls at most one method of {@code callback}, on the UI thread; the calculator ignores
     * the call if the formula changed meanwhile.
     */
    int onEquals(Activity activity, String formula, char groupingSeparator,
            char decimalSeparator, EqualsCallback callback);

    /**
     * The banner above the display, or null to hide it. Asked when the calculator resumes and
     * whenever the formula changed.
     */
    default Banner banner(String formula, char groupingSeparator, char decimalSeparator) {
        return null;
    }

    /**
     * Fills or hides the two areas that the calculator reserves for the hook in its main layout,
     * both empty FrameLayouts and hidden by default: {@code header} above the display and
     * {@code footer} between the display and the keypad. {@code display} is the calculator's
     * display. Called when the calculator resumes and whenever the formula changed.
     */
    default void updateViews(Activity activity, ViewGroup header, ViewGroup footer, View display,
            String formula, char groupingSeparator, char decimalSeparator) {
    }

    /**
     * Texts and colors of the banner above the display.
     */
    final class Banner {
        /** Highest value of {@link #strength}. */
        public static final int STRENGTH_MAX = 3;

        final String title;
        final String strengthLabel;
        final int strength;
        final String cancelLabel;
        final Runnable onCancel;
        final int backgroundColor;
        final int textColor;

        /**
         * @param strength filled part of the strength bar, 0 to {@link #STRENGTH_MAX}
         * @param onCancel called on the UI thread when the cancel action is tapped
         */
        public Banner(String title, String strengthLabel, int strength, String cancelLabel,
                Runnable onCancel, int backgroundColor, int textColor) {
            this.title = title;
            this.strengthLabel = strengthLabel;
            this.strength = strength;
            this.cancelLabel = cancelLabel;
            this.onCancel = onCancel;
            this.backgroundColor = backgroundColor;
            this.textColor = textColor;
        }
    }

    /**
     * The decision for a pending "=".
     */
    interface EqualsCallback {
        /** Evaluate the formula as usual. */
        void evaluate();

        /** Clear the formula without evaluating it and without adding it to the history. */
        void consume();
    }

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
