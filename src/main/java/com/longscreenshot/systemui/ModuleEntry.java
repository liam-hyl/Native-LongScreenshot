// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * LSPosed entry point. The module works in two scopes:
 *
 * <ul>
 *   <li><b>System UI ({@code com.android.systemui})</b> — the actual long-screenshot module:
 *       injects the button into {@code LongScreenshotActivity} and runs the capture in the
 *       {@code :screenshot} process.</li>
 *   <li><b>System Framework ({@code android})</b> — optional but recommended: while a capture is
 *       running, volume keys are consumed in {@code PhoneWindowManager} so the volume never
 *       changes and no volume panel pops up. Without this scope the volume key still stops the
 *       capture (via the volume-changed broadcast), but the panel may flash.</li>
 * </ul>
 */
public final class ModuleEntry implements IXposedHookLoadPackage {

    private static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    private static final String ACTIVITY_CLASS =
            "com.android.systemui.screenshot.scroll.LongScreenshotActivity";

    private static volatile boolean systemUiInstalled;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam loadPackageParam) {
        try {
            if (loadPackageParam == null) {
                return;
            }
            if ("android".equals(loadPackageParam.packageName)) {
                installVolumeKeyHook(loadPackageParam);
                return;
            }
            if (!SYSTEMUI_PACKAGE.equals(loadPackageParam.packageName)) {
                return;
            }
            installSystemUiHooks(loadPackageParam);
        } catch (Throwable throwable) {
            // Never let a module failure take down SystemUI or system_server.
            ModuleLog.e("handleLoadPackage failed", throwable);
        }
    }

    private void installSystemUiHooks(XC_LoadPackage.LoadPackageParam loadPackageParam) {
        try {
            ModuleLog.i("load package=" + loadPackageParam.packageName
                    + " process=" + loadPackageParam.processName
                    + " sdk=" + Build.VERSION.SDK_INT
                    + " release=" + Build.VERSION.RELEASE);
            if (systemUiInstalled) {
                return;
            }
            systemUiInstalled = true;
            Class<?> activityClass = loadPackageParam.classLoader.loadClass(ACTIVITY_CLASS);
            XposedHelpers.findAndHookMethod(activityClass, "onCreate", Bundle.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                PreviewInjector.inject((android.app.Activity) param.thisObject);
                            } catch (Throwable throwable) {
                                ModuleLog.e("PreviewInjector.inject failed", throwable);
                            }
                        }
                    });
            XposedHelpers.findAndHookMethod(activityClass, "onStart", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        android.app.Activity activity = (android.app.Activity) param.thisObject;
                        Object preview = Reflect.get(activity, "mPreview");
                        boolean hasDrawable = preview instanceof android.widget.ImageView
                                && ((android.widget.ImageView) preview).getDrawable() != null;
                        ModuleLog.i("onStart: previewDrawable=" + hasDrawable);
                    } catch (Throwable throwable) {
                        ModuleLog.w("onStart probe failed: " + throwable);
                    }
                }
            });
            ModuleLog.i("hook installed: " + ACTIVITY_CLASS + "#onCreate/#onStart");
        } catch (Throwable throwable) {
            ModuleLog.e("installSystemUiHooks failed", throwable);
        }
    }

    /**
     * system_server side: consume volume keys while a capture is running.
     *
     * <p>SystemUI writes {@code StopChannel.KEY_UNTIL} (a wall-clock deadline) into secure
     * settings for the duration of a capture. While that deadline is in the future every volume
     * key press is swallowed here, so the volume never changes and SystemUI's volume panel never
     * shows. The key press also broadcasts {@link StopChannel#ACTION_STOP} back to SystemUI to
     * end the capture early.</p>
     */
    private void installVolumeKeyHook(XC_LoadPackage.LoadPackageParam loadPackageParam) {
        try {
            Class<?> policy = loadPackageParam.classLoader
                    .loadClass("com.android.server.policy.PhoneWindowManager");
            XposedHelpers.findAndHookMethod(policy, "interceptKeyBeforeQueueing",
                    KeyEvent.class, int.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            try {
                                Object arg = param.args.length > 0 ? param.args[0] : null;
                                if (!(arg instanceof KeyEvent)) {
                                    return;
                                }
                                KeyEvent event = (KeyEvent) arg;
                                int keyCode = event.getKeyCode();
                                if (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN
                                        && keyCode != KeyEvent.KEYCODE_VOLUME_UP) {
                                    return;
                                }
                                Context context = (Context) XposedHelpers.getObjectField(
                                        param.thisObject, "mContext");
                                if (context == null) {
                                    return;
                                }
                                long until;
                                try {
                                    until = Settings.Secure.getLong(context.getContentResolver(),
                                            StopChannel.KEY_UNTIL, 0L);
                                } catch (Throwable throwable) {
                                    XposedBridge.log("LongSS: read capture window failed: "
                                            + throwable);
                                    return;
                                }
                                if (until <= 0) {
                                    return; // no capture running, fingers off the volume keys
                                }
                                long now = System.currentTimeMillis();
                                XposedBridge.log("LongSS: volume key " + keyCode
                                        + " until=" + until + " now=" + now
                                        + " consume=" + (until > now));
                                if (until <= now) {
                                    return;
                                }
                                // Swallow the key: volume stays untouched, no panel shows up.
                                param.setResult(0);
                                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                                    Intent intent = new Intent(StopChannel.ACTION_STOP);
                                    intent.setPackage(StopChannel.SYSTEMUI_PACKAGE);
                                    context.sendBroadcast(intent);
                                    XposedBridge.log("LongSS: volume key consumed, stop requested");
                                }
                            } catch (Throwable throwable) {
                                XposedBridge.log("LongSS: volume hook failed: " + throwable);
                            }
                        }
                    });
            // Tell SystemUI that this hook is alive in the current boot. Writing from
            // systemReady() is the reliable path (secure settings are ready by then).
            XposedHelpers.findAndHookMethod(policy, "systemReady", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Context context = (Context) XposedHelpers.getObjectField(
                                param.thisObject, "mContext");
                        StopChannel.markHookActive(context);
                    } catch (Throwable throwable) {
                        XposedBridge.log("LongSS: marking hook active failed: " + throwable);
                    }
                }
            });
            scheduleHookMarker();
            ModuleLog.i("hook installed: system_server volume keys");
        } catch (Throwable throwable) {
            ModuleLog.e("installVolumeKeyHook failed", throwable);
        }
    }

    /**
     * Fallback for the (unlikely) case where the module is injected after
     * {@code PhoneWindowManager.systemReady()} already ran: retry writing the marker from the
     * system context until secure settings are writable.
     */
    private void scheduleHookMarker() {
        try {
            final Handler handler = new Handler(Looper.getMainLooper());
            final int[] attempts = {0};
            Runnable task = new Runnable() {
                @Override
                public void run() {
                    Context context = systemContext();
                    if (context != null) {
                        StopChannel.markHookActive(context);
                        return;
                    }
                    if (++attempts[0] < 20) {
                        handler.postDelayed(this, 15_000L);
                    }
                }
            };
            handler.postDelayed(task, 15_000L);
        } catch (Throwable throwable) {
            XposedBridge.log("LongSS: schedule hook marker failed: " + throwable);
        }
    }

    private static Context systemContext() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Object thread = activityThread.getMethod("currentActivityThread").invoke(null);
            if (thread == null) {
                return null;
            }
            Object context = activityThread.getMethod("getSystemContext").invoke(thread);
            return context instanceof Context ? (Context) context : null;
        } catch (Throwable throwable) {
            return null;
        }
    }
}
