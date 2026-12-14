/*
 * Added for SimpleGo: hook that lets the app act on the formula without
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
     * True if the calculator must not show the instant result of {@code formula} below it while it
     * is typed: the result then appears only after "=", when the hook lets it be evaluated. Asked
     * after {@link #onFormulaChanged} for the same formula.
     */
    default boolean holdsInstantResult(String formula, char groupingSeparator,
            char decimalSeparator) {
        return false;
    }

    /**
     * "=" was pressed for a formula that the calculator would evaluate.
     * Return {@link #EVALUATE}, {@link #CONSUMED} or {@link #PENDING}. After PENDING the hook
     * calls at most one method of {@code callback}, on the UI thread; the calculator ignores
     * the call if the formula changed meanwhile.
     */
    int onEquals(Activity activity, String formula, char groupingSeparator,
            char decimalSeparator, EqualsCallback callback);

    /**
     * Fills or hides the two areas that the calculator reserves for the hook in its main layout,
     * both empty FrameLayouts and hidden by default: {@code header} above the display and
     * {@code footer} between the display and the keypad. {@code display} is the calculator's
     * display. Called when the calculator resumes, whenever the formula changed and whenever the
     * calculator changes its state; {@code formula} is the formula the display shows, empty in
     * the result state, where the result has taken its place.
     */
    default void updateViews(Activity activity, ViewGroup header, ViewGroup footer, View display,
            String formula, char groupingSeparator, char decimalSeparator) {
    }

    /**
     * Whether the display shows the memory indicator "M". {@code stored} is true while the memory
     * holds a value; a calculator without a hook shows the indicator exactly then.
     */
    default boolean showsMemory(boolean stored) {
        return stored;
    }

    /**
     * The number the display shows as its open bracket count "( n", or 0 for none. {@code open} is
     * the number of brackets the formula leaves open; a calculator without a hook shows that.
     */
    default int openBracketsShown(int open) {
        return open;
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
        private static volatile Runnable sIndicatorListener;

        private Registry() {
        }

        public static void set(FormulaHook hook) {
            sHook = hook;
        }

        static FormulaHook get() {
            return sHook;
        }

        /** The calculator in front listens while it is shown; null when none is. */
        static void setIndicatorListener(Runnable listener) {
            sIndicatorListener = listener;
        }

        /**
         * What {@link #showsMemory} or {@link #openBracketsShown} answers may have changed: the
         * calculator in front draws its indicators again. Call on the UI thread.
         */
        public static void indicatorsChanged() {
            final Runnable listener = sIndicatorListener;
            if (listener != null) {
                listener.run();
            }
        }
    }
}
