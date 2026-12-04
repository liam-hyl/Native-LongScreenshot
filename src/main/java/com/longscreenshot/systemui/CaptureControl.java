// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.provider.Settings;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Stop control for a running capture.
 *
 * <p>There is deliberately no notification and no fallback based on
 * {@code VOLUME_CHANGED_ACTION}: stream volumes change for many unrelated reasons and treating
 * those as key presses aborted healthy captures. The only way to stop early is the volume-key
 * hook in system_server (System Framework scope), which publishes a capture window here and sends
 * {@link StopChannel#ACTION_STOP} when it swallows a key.</p>
 */
final class CaptureControl {

    private final Context context;
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);
    private BroadcastReceiver receiver;
    private boolean active;

    CaptureControl(Context context) {
        this.context = context;
    }

    boolean isStopRequested() {
        return stopRequested.get();
    }

    /** Registers the stop receiver and publishes the capture window for system_server. */
    void start() {
        if (active) {
            return;
        }
        active = true;
        try {
            receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    ModuleLog.i("stop requested by the volume-key hook");
                    stopRequested.set(true);
                }
            };
            IntentFilter filter = new IntentFilter(StopChannel.ACTION_STOP);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Exported on purpose: system_server (uid 1000) sends the stop broadcast.
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(receiver, filter);
            }
        } catch (Throwable throwable) {
            ModuleLog.w("register stop receiver failed: " + throwable);
            receiver = null;
        }
        publishWindow();
    }

    /** Unregisters the receiver and closes the capture window. */
    void stop() {
        try {
            if (receiver != null) {
                context.unregisterReceiver(receiver);
            }
        } catch (Throwable throwable) {
            ModuleLog.w("unregister stop receiver failed: " + throwable);
        }
        receiver = null;
        try {
            Settings.Secure.putLong(context.getContentResolver(), StopChannel.KEY_UNTIL, 0L);
        } catch (Throwable throwable) {
            ModuleLog.w("clear capture window failed: " + throwable);
        }
        active = false;
    }

    private void publishWindow() {
        long until = System.currentTimeMillis() + StopChannel.MAX_WINDOW_MS;
        try {
            Settings.Secure.putLong(context.getContentResolver(), StopChannel.KEY_UNTIL, until);
            ModuleLog.i("volume-key capture window published until " + until);
        } catch (Throwable throwable) {
            ModuleLog.w("publish capture window failed: " + throwable);
        }
    }
}
