// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.provider.Settings;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Progress notification and stop control for a running capture.
 *
 * <p>Two ways to end the capture early:</p>
 * <ul>
 *   <li><b>Volume key</b> — handled in system_server by the {@code PhoneWindowManager} hook
 *       (System Framework scope): the key is swallowed there and a stop broadcast is sent to this
 *       process. Do not infer a stop from {@code VOLUME_CHANGED_ACTION} here: other components
 *       change stream volumes all the time and that used to abort healthy captures.</li>
 *   <li>The "停止" action of the progress notification.</li>
 * </ul>
 *
 * <p>Either way only a flag is set; the capture thread checks it between frames and stitches
 * whatever was captured so far.</p>
 */
final class CaptureNotifier {

    private static final String CHANNEL_ID = "longscreenshot_capture";
    private static final String ACTION_STOP = StopChannel.ACTION_STOP;
    private static final int NOTIFICATION_ID = 0x4C53;

    private final Context context;
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);
    private BroadcastReceiver receiver;
    private boolean shown;

    CaptureNotifier(Context context) {
        this.context = context;
    }

    boolean isStopRequested() {
        return stopRequested.get();
    }

    void show(int frames) {
        try {
            if (!shown) {
                registerReceiver();
                createChannel();
                publishCaptureWindow();
                shown = true;
            }
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.notify(NOTIFICATION_ID, build(frames));
            }
        } catch (Throwable throwable) {
            ModuleLog.w("notify failed: " + throwable);
        }
    }

    void dismiss() {
        try {
            if (receiver != null) {
                context.unregisterReceiver(receiver);
                receiver = null;
            }
            clearCaptureWindow();
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.cancel(NOTIFICATION_ID);
            }
        } catch (Throwable throwable) {
            ModuleLog.w("dismiss notification failed: " + throwable);
        }
        shown = false;
    }

    /**
     * Tells system_server (PhoneWindowManager hook) that volume keys should be swallowed until
     * this deadline. Secure settings are readable/writable by SystemUI (WRITE_SECURE_SETTINGS).
     */
    private void publishCaptureWindow() {
        long until = System.currentTimeMillis() + StopChannel.MAX_WINDOW_MS;
        try {
            Settings.Secure.putLong(context.getContentResolver(), StopChannel.KEY_UNTIL, until);
            long readBack = Settings.Secure.getLong(context.getContentResolver(),
                    StopChannel.KEY_UNTIL, -1L);
            ModuleLog.i("volume-key capture window published: " + until
                    + " (read back " + readBack + ")");
        } catch (Throwable throwable) {
            ModuleLog.w("publish capture window failed: " + throwable);
        }
    }

    private void clearCaptureWindow() {
        try {
            Settings.Secure.putLong(context.getContentResolver(), StopChannel.KEY_UNTIL, 0L);
        } catch (Throwable throwable) {
            ModuleLog.w("clear capture window failed: " + throwable);
        }
    }

    private void registerReceiver() {
        IntentFilter filter = new IntentFilter(ACTION_STOP);
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                ModuleLog.i("stop requested by user");
                stopRequested.set(true);
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Exported on purpose: system_server (uid 1000) sends the stop broadcast when it
            // swallows a volume key. The receiver only exists while a capture is running.
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
    }

    private void createChannel() {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "长截屏",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("长截屏进行中时显示，可一键停止");
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private Notification build(int frames) {
        Intent stop = new Intent(ACTION_STOP).setPackage(context.getPackageName());
        PendingIntent pending = PendingIntent.getBroadcast(context, 0, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Action action = new Notification.Action.Builder(
                Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
                "停止", pending).build();
        return new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("长截屏进行中")
                .setContentText("已截取 " + frames + " 屏 · 点「停止」或按音量键结束")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .addAction(action)
                .build();
    }
}
