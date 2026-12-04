// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** Toast helper that is safe to call from any thread. */
final class Ui {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Ui() {
    }

    static void toast(final Context context, final CharSequence text) {
        if (context == null || text == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Toast.makeText(context, text, Toast.LENGTH_LONG).show();
                } catch (Throwable throwable) {
                    ModuleLog.w("toast failed: " + throwable);
                }
            }
        });
    }

    static void post(Runnable runnable) {
        MAIN.post(runnable);
    }

    static void postDelayed(Runnable runnable, long delayMs) {
        MAIN.postDelayed(runnable, delayMs);
    }
}
