// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Cross-process handshake between SystemUI (capture side) and system_server (volume key
 * interception side).
 *
 * <p>While a capture is running SystemUI writes {@link #KEY_UNTIL} into secure settings; the
 * {@code PhoneWindowManager} hook in system_server consumes volume keys until that timestamp and
 * broadcasts {@link #ACTION_STOP} back to SystemUI. The timestamp guarantees that the volume
 * keys can never stay swallowed if the capture process dies.</p>
 *
 * <p>The System Framework scope is mandatory: after {@code PhoneWindowManager.systemReady()} the
 * hook writes {@link #KEY_HOOK_AT}. SystemUI compares it with the current boot time and refuses
 * to start a capture when the hook is missing, so the user always gets a working volume-key stop
 * instead of a silently degraded capture.</p>
 */
final class StopChannel {

    static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    static final String ACTION_STOP = "com.longscreenshot.systemui.action.STOP_CAPTURE";
    static final String KEY_UNTIL = "longscreenshot_capture_until";
    static final String KEY_HOOK_AT = "longscreenshot_hook_at";
    /** Max time the volume keys may be swallowed (safety net). */
    static final long MAX_WINDOW_MS = 120_000L;

    private StopChannel() {
    }

    /** True when the system_server hook has already run in the current boot. */
    static boolean isHookActive(Context context) {
        try {
            long hookAt = Settings.Secure.getLong(context.getContentResolver(), KEY_HOOK_AT, 0L);
            long bootAt = System.currentTimeMillis() - SystemClock.elapsedRealtime();
            return hookAt >= bootAt;
        } catch (Throwable throwable) {
            ModuleLog.w("read hook marker failed: " + throwable);
            return false;
        }
    }

    /** Called from system_server once {@code PhoneWindowManager} is ready. */
    static void markHookActive(Context context) {
        if (context == null) {
            return;
        }
        try {
            Settings.Secure.putLong(context.getContentResolver(), KEY_HOOK_AT,
                    System.currentTimeMillis());
            ModuleLog.i("system_server hook marked active");
        } catch (Throwable throwable) {
            ModuleLog.w("write hook marker failed: " + throwable);
        }
    }
}
