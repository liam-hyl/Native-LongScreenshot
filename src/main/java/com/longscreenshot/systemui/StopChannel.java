// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

/**
 * Cross-process handshake between SystemUI (capture side) and system_server (volume key
 * interception side).
 *
 * <p>While a capture is running SystemUI writes {@link #KEY_UNTIL} into secure settings; the
 * {@code PhoneWindowManager} hook in system_server consumes volume keys until that timestamp and
 * broadcasts {@link #ACTION_STOP} back to SystemUI. The timestamp guarantees that the volume
 * keys can never stay swallowed if the capture process dies.</p>
 */
final class StopChannel {

    static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    static final String ACTION_STOP = "com.longscreenshot.systemui.action.STOP_CAPTURE";
    static final String KEY_UNTIL = "longscreenshot_capture_until";
    /** Max time the volume keys may be swallowed (safety net). */
    static final long MAX_WINDOW_MS = 120_000L;

    private StopChannel() {
    }
}
