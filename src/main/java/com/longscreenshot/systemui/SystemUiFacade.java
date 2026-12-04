// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Process;
import android.os.UserHandle;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.View;
import android.view.WindowInsets;

import java.lang.reflect.Method;

/**
 * Access to the SystemUI activity state we need, verified against the shipped APK:
 * {@code LongScreenshotActivity} exposes public fields {@code mLongScreenshot}
 * ({@code ScrollCaptureController$BitmapScreenshot}), {@code mLongScreenshotHolder}
 * ({@code LongScreenshotData}), {@code mActionIntentCreator} and {@code mScreenshotUserHandle}.
 */
final class SystemUiFacade {

    static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    static final String ACTIVITY_CLASS =
            "com.android.systemui.screenshot.scroll.LongScreenshotActivity";

    private SystemUiFacade() {
    }

    static int id(Context context, String name) {
        return context.getResources().getIdentifier(name, "id", SYSTEMUI_PACKAGE);
    }

    static int drawableId(Context context, String name) {
        return context.getResources().getIdentifier(name, "drawable", SYSTEMUI_PACKAGE);
    }

    static Object longScreenshot(Activity activity) {
        return Reflect.get(activity, "mLongScreenshot");
    }

    static Object holder(Activity activity) {
        return Reflect.get(activity, "mLongScreenshotHolder");
    }

    static Object actionIntentCreator(Activity activity) {
        return Reflect.get(activity, "mActionIntentCreator");
    }

    static UserHandle userHandle(Activity activity) {
        Object value = Reflect.get(activity, "mScreenshotUserHandle");
        return value instanceof UserHandle ? (UserHandle) value : Process.myUserHandle();
    }

    /** @return {@code {top, bottom}} of the system bars, or zeros when unavailable. */
    static int[] systemBarInsets(Activity activity) {
        int[] result = new int[]{0, 0};
        try {
            View decor = activity.getWindow().getDecorView();
            WindowInsets insets = decor.getRootWindowInsets();
            if (insets != null) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                result[0] = bars.top;
                result[1] = bars.bottom;
            }
        } catch (Throwable throwable) {
            ModuleLog.w("systemBarInsets failed: " + throwable);
        }
        return result;
    }

    static int displayId(Activity activity) {
        try {
            Display display = activity.getDisplay();
            if (display != null) {
                return display.getDisplayId();
            }
        } catch (Throwable throwable) {
            ModuleLog.w("displayId failed: " + throwable);
        }
        return Display.DEFAULT_DISPLAY;
    }

    /** @return {@code {widthPixels, heightPixels}} of the real display. */
    static int[] realSize(Activity activity) {
        DisplayMetrics metrics = new DisplayMetrics();
        try {
            Display display = activity.getDisplay();
            if (display != null) {
                display.getRealMetrics(metrics);
            }
        } catch (Throwable throwable) {
            ModuleLog.w("getRealMetrics failed: " + throwable);
        }
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) {
            metrics = activity.getResources().getDisplayMetrics();
        }
        return new int[]{metrics.widthPixels, metrics.heightPixels};
    }

    /**
     * Build the same intent SystemUI uses to open the preview, preferring the real
     * {@code ActionIntentCreator} so future extra keys are kept in sync.
     */
    static Intent createLongScreenshotIntent(Object creator, Context context, UserHandle user, Uri uri) {
        if (creator != null) {
            Method method = Reflect.method(creator.getClass(), "createLongScreenshotIntent",
                    UserHandle.class, Uri.class);
            if (method != null) {
                try {
                    Object intent = method.invoke(creator, user, uri);
                    if (intent instanceof Intent) {
                        return (Intent) intent;
                    }
                } catch (Throwable throwable) {
                    ModuleLog.w("createLongScreenshotIntent failed: " + throwable);
                }
            }
        }
        Intent intent = new Intent();
        intent.setClassName(SYSTEMUI_PACKAGE, ACTIVITY_CLASS);
        intent.putExtra("screenshot-userhandle", user);
        intent.putExtra("original-screenshot", uri);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        return intent;
    }
}
