// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.graphics.Bitmap;
import android.graphics.Rect;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Screenshot capture that mirrors what SystemUI itself does in
 * {@code com.android.systemui.screenshot.ImageCaptureImpl#captureDisplay}:
 *
 * <pre>
 * ScreenCaptureInternal.CaptureArgs.Builder().setSourceCrop(rect).build()
 * ScreenCaptureInternal.createSyncCaptureListener()
 * IWindowManager.captureDisplay(displayId, args, listener)
 * listener.getBuffer().asBitmap()
 * </pre>
 *
 * <p>Running inside the SystemUI process is what makes this possible: the package holds
 * {@code android.permission.READ_FRAME_BUFFER} and has hidden API enforcement disabled
 * ({@code hiddenApiEnforcementPolicy=0}), so no root, Shizuku or MediaProjection is needed.</p>
 */
final class ScreenCaptureApi {

    private Object windowManager;
    private Class<?> argsClass;
    private Class<?> listenerClass;
    private Class<?> bufferClass;
    private Constructor<?> builderConstructor;
    private Method setSourceCrop;
    private Method build;
    private Method createSyncListener;
    private Method captureDisplay;
    private Method getBuffer;
    private Method asBitmap;
    private boolean ready;
    private String failure;

    synchronized boolean init() {
        if (ready) {
            return true;
        }
        if (failure != null) {
            return false;
        }
        try {
            Class<?> screenCapture = Class.forName("android.window.ScreenCaptureInternal");
            argsClass = Class.forName("android.window.ScreenCaptureInternal$CaptureArgs");
            Class<?> builderClass = Class.forName("android.window.ScreenCaptureInternal$CaptureArgs$Builder");

            createSyncListener = screenCapture.getMethod("createSyncCaptureListener");
            createSyncListener.setAccessible(true);

            builderConstructor = builderClass.getConstructor();
            setSourceCrop = builderClass.getMethod("setSourceCrop", Rect.class);
            setSourceCrop.setAccessible(true);
            build = builderClass.getMethod("build");
            build.setAccessible(true);

            // createSyncCaptureListener() returns the concrete SynchronousScreenCaptureListener
            // subclass, which is where getBuffer() is declared.
            Object probe = createSyncListener.invoke(null);
            if (probe == null) {
                throw new IllegalStateException("createSyncCaptureListener returned null");
            }
            listenerClass = probe.getClass();
            getBuffer = listenerClass.getMethod("getBuffer");
            getBuffer.setAccessible(true);
            bufferClass = getBuffer.getReturnType();
            asBitmap = bufferClass.getMethod("asBitmap");
            asBitmap.setAccessible(true);

            windowManager = obtainWindowManager();
            captureDisplay = findCaptureDisplay(windowManager, argsClass, listenerClass);
            if (captureDisplay == null) {
                throw new NoSuchMethodException(
                        "IWindowManager.captureDisplay(int, CaptureArgs, ScreenCaptureListener)");
            }
            ready = true;
            ModuleLog.i("ScreenCaptureApi ready (IWindowManager="
                    + windowManager.getClass().getName() + ")");
            return true;
        } catch (Throwable throwable) {
            failure = String.valueOf(throwable);
            ModuleLog.e("ScreenCaptureApi init failed", throwable);
            return false;
        }
    }

    private static Object obtainWindowManager() throws Exception {
        Class<?> global = Class.forName("android.view.WindowManagerGlobal");
        try {
            Method method = global.getMethod("getWindowManagerService");
            method.setAccessible(true);
            Object service = method.invoke(null);
            if (service != null) {
                return service;
            }
        } catch (NoSuchMethodException ignored) {
            // Older builds only expose the instance field.
        }
        Object instance = global.getMethod("getInstance").invoke(null);
        Object service = Reflect.get(instance, "mWindowManager");
        if (service == null) {
            throw new IllegalStateException("WindowManagerGlobal.mWindowManager is null");
        }
        return service;
    }

    private static Method findCaptureDisplay(Object windowManager, Class<?> argsClass,
                                             Class<?> listenerClass) {
        for (Method candidate : windowManager.getClass().getMethods()) {
            if (!"captureDisplay".equals(candidate.getName())) {
                continue;
            }
            Class<?>[] types = candidate.getParameterTypes();
            if (types.length == 3 && types[0] == int.class
                    && types[1] == argsClass && types[2].isAssignableFrom(listenerClass)) {
                candidate.setAccessible(true);
                return candidate;
            }
        }
        return null;
    }

    /** @return a software ARGB_8888 bitmap of the whole display, or {@code null}. */
    Bitmap capture(int displayId) {
        if (!init()) {
            return null;
        }
        try {
            Object builder = builderConstructor.newInstance();
            setSourceCrop.invoke(builder, (Object) null);
            Object args = build.invoke(builder);
            Object listener = createSyncListener.invoke(null);
            captureDisplay.invoke(windowManager, displayId, args, listener);
            Object buffer = getBuffer.invoke(listener);
            if (buffer == null) {
                ModuleLog.w("capture returned no buffer");
                return null;
            }
            Object bitmap = asBitmap.invoke(buffer);
            return bitmap instanceof Bitmap ? (Bitmap) bitmap : null;
        } catch (Throwable throwable) {
            ModuleLog.e("capture failed", throwable);
            return null;
        }
    }

    String failureReason() {
        return failure;
    }
}
