// SPDX-License-Identifier: GPL-3.0-only

package win.liamhui.longscreenshot;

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
 * <p>Android 17 (LineageOS 24) moved the class to {@code android.window.ScreenCaptureInternal};
 * Android 14–16 (LineageOS 21–23) use the public {@code android.window.ScreenCapture}. Both expose
 * the same shape, so the module binds whichever one exists.</p>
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
    private String activeClass;

    /** Newest first: Android 17 renamed the internal class. */
    private static final String[] CAPTURE_CLASSES = new String[]{
            "android.window.ScreenCaptureInternal",
            "android.window.ScreenCapture",
    };

    synchronized boolean init() {
        if (ready) {
            return true;
        }
        if (failure != null) {
            return false;
        }
        Throwable last = null;
        for (String className : CAPTURE_CLASSES) {
            try {
                bind(className);
                ready = true;
                activeClass = className;
                ModuleLog.i("ScreenCaptureApi ready via " + className + " (IWindowManager="
                        + windowManager.getClass().getName() + ")");
                return true;
            } catch (Throwable throwable) {
                last = throwable;
                ModuleLog.w("capture API " + className + " unavailable: " + throwable);
            }
        }
        failure = String.valueOf(last);
        ModuleLog.e("ScreenCaptureApi init failed", last);
        return false;
    }

    /** Fully-qualified name of the capture class in use, or {@code "none"}. */
    synchronized String activeClassName() {
        return activeClass != null ? activeClass : "none";
    }

    /** Binds the CaptureArgs/Listener/captureDisplay triple of one {@code ScreenCapture*} class. */
    private void bind(String screenCaptureName) throws Exception {
        Class<?> screenCapture = Class.forName(screenCaptureName);
        argsClass = Class.forName(screenCaptureName + "$CaptureArgs");
        Class<?> builderClass = Class.forName(screenCaptureName + "$CaptureArgs$Builder");

        Method syncListener = screenCapture.getMethod("createSyncCaptureListener");
        syncListener.setAccessible(true);

        Constructor<?> builderConstructor = builderClass.getConstructor();
        Method setCrop = builderClass.getMethod("setSourceCrop", Rect.class);
        setCrop.setAccessible(true);
        Method buildArgs = builderClass.getMethod("build");
        buildArgs.setAccessible(true);

        // createSyncCaptureListener() returns the concrete SynchronousScreenCaptureListener
        // subclass, which is where getBuffer() is declared.
        Object probe = syncListener.invoke(null);
        if (probe == null) {
            throw new IllegalStateException("createSyncCaptureListener returned null");
        }
        Class<?> listener = probe.getClass();
        Method getBufferMethod = listener.getMethod("getBuffer");
        getBufferMethod.setAccessible(true);
        Class<?> buffer = getBufferMethod.getReturnType();
        Method toBitmap = buffer.getMethod("asBitmap");
        toBitmap.setAccessible(true);

        Object wm = obtainWindowManager();
        Method capture = findCaptureDisplay(wm, argsClass, listener);
        if (capture == null) {
            throw new NoSuchMethodException(
                    "IWindowManager.captureDisplay(int, " + screenCaptureName
                            + "$CaptureArgs, ScreenCaptureListener)");
        }

        this.createSyncListener = syncListener;
        this.builderConstructor = builderConstructor;
        this.setSourceCrop = setCrop;
        this.build = buildArgs;
        this.listenerClass = listener;
        this.getBuffer = getBufferMethod;
        this.bufferClass = buffer;
        this.asBitmap = toBitmap;
        this.windowManager = wm;
        this.captureDisplay = capture;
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
