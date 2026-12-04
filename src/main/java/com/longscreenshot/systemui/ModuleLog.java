// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.util.Log;

/** Thin logging wrapper so every message can be filtered with `adb logcat -s LongSS`. */
public final class ModuleLog {

    public static final String TAG = "LongSS";

    private ModuleLog() {
    }

    public static void d(String message) {
        Log.d(TAG, message);
    }

    public static void i(String message) {
        Log.i(TAG, message);
    }

    public static void w(String message) {
        Log.w(TAG, message);
    }

    public static void e(String message) {
        Log.e(TAG, message);
    }

    public static void e(String message, Throwable throwable) {
        Log.e(TAG, message, throwable);
    }
}
