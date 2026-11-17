/*
 * Added for SENTINEL X: the calculator follows the language of the phone, like the system
 * calculator, never the app language that the messenger sets for the process.
 */

package com.android.calculator2;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Bundle;
import android.os.LocaleList;

import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The messenger sets its app language as the default locale of the process
 * ({@code Locale.setDefault}) and on the resources it shares. The calculator activities attach
 * a base context with the locales of the phone, so that their resources (labels, menus,
 * messages) are in the system language, and while one of them is created or started the default
 * locale of the process is the system locale, so that the number format (KeyMaps), the dates of
 * the history and everything else the framework formats with the default locale follow the
 * phone as well. When the last calculator activity stops, the default locale it replaced is
 * restored, unless somebody else (the messenger opening on top) set another one meanwhile.
 * Called only on the UI thread.
 */
final class SystemLocale {
    // Every calculator activity that attached its base context here
    private static final Set<Activity> sAttached =
            Collections.newSetFromMap(new WeakHashMap<>());
    // The calculator activities between create and stop, or started
    private static final Set<Activity> sActive = new HashSet<>();
    private static Locale sReplaced;
    private static Locale sSystem;
    private static boolean sCallbacksRegistered;

    private SystemLocale() {
    }

    /** For {@code attachBaseContext} of a calculator activity. */
    static Context attach(Activity activity, Context base) {
        sAttached.add(activity);
        if (!sCallbacksRegistered) {
            ((Application) base.getApplicationContext())
                    .registerActivityLifecycleCallbacks(new Callbacks());
            sCallbacksRegistered = true;
        }
        final Configuration override = new Configuration();
        override.setLocales(systemLocales());
        return base.createConfigurationContext(override);
    }

    private static LocaleList systemLocales() {
        return Resources.getSystem().getConfiguration().getLocales();
    }

    private static void enter(Activity activity) {
        if (!sAttached.contains(activity)) {
            return;
        }
        if (sActive.isEmpty()) {
            sReplaced = Locale.getDefault();
        }
        sActive.add(activity);
        sSystem = systemLocales().get(0);
        if (!sSystem.equals(Locale.getDefault())) {
            Locale.setDefault(sSystem);
        }
    }

    private static void leave(Activity activity) {
        if (!sActive.remove(activity) || !sActive.isEmpty()) {
            return;
        }
        if (sSystem.equals(Locale.getDefault()) && !sReplaced.equals(sSystem)) {
            Locale.setDefault(sReplaced);
        }
        sReplaced = null;
    }

    private static final class Callbacks implements Application.ActivityLifecycleCallbacks {
        // Dispatched from Activity.onCreate(), before the calculator builds its views
        @Override
        public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            enter(activity);
        }

        @Override
        public void onActivityStarted(Activity activity) {
            enter(activity);
        }

        @Override
        public void onActivityResumed(Activity activity) {
        }

        @Override
        public void onActivityPaused(Activity activity) {
        }

        @Override
        public void onActivityStopped(Activity activity) {
            leave(activity);
        }

        @Override
        public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
        }

        @Override
        public void onActivityDestroyed(Activity activity) {
            leave(activity);
            sAttached.remove(activity);
        }
    }
}
