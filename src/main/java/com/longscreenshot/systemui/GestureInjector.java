// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.os.IBinder;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

import java.lang.reflect.Method;

/**
 * Injects synthetic swipe gestures through {@code IInputManager.injectInputEvent}.
 *
 * <p>SystemUI itself holds {@code android.permission.INJECT_EVENTS} (verified in the on-device
 * package dump of this ROM), so the module can inject gestures from inside the SystemUI process
 * without Shizuku, root, MediaProjection or an accessibility service.</p>
 */
final class GestureInjector {

    private static final int INJECT_MODE_ASYNC = 0;

    private Object inputManager;
    private Method injectInputEvent;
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
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Object binder = serviceManager.getMethod("getService", String.class)
                    .invoke(null, "input");
            if (binder == null) {
                throw new IllegalStateException("input service is not available");
            }
            Class<?> stub = Class.forName("android.hardware.input.IInputManager$Stub");
            inputManager = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
            if (inputManager == null) {
                throw new IllegalStateException("IInputManager is null");
            }
            injectInputEvent = Reflect.methodByName(inputManager, "injectInputEvent", 2,
                    int.class);
            if (injectInputEvent == null) {
                throw new NoSuchMethodException("IInputManager.injectInputEvent(MotionEvent, int)");
            }
            ready = true;
            ModuleLog.i("GestureInjector ready (" + inputManager.getClass().getName() + ")");
            return true;
        } catch (Throwable throwable) {
            failure = String.valueOf(throwable);
            ModuleLog.e("GestureInjector init failed", throwable);
            return false;
        }
    }

    /**
     * One finger swipe. {@code fromY > toY} scrolls the content up (towards the end of a page),
     * {@code fromY < toY} scrolls it down (towards the top).
     *
     * @return true when every event was accepted by InputManager
     */
    boolean swipe(int screenWidth, int fromY, int toY, int durationMs) {
        if (!init()) {
            return false;
        }
        int x = screenWidth / 2;
        long downTime = SystemClock.uptimeMillis();
        boolean ok = send(MotionEvent.ACTION_DOWN, downTime, downTime, x, fromY);
        int steps = Math.max(6, durationMs / 16);
        for (int step = 1; step <= steps; step++) {
            long eventTime = downTime + (long) durationMs * step / steps;
            float y = fromY + (toY - fromY) * (float) step / steps;
            ok &= send(MotionEvent.ACTION_MOVE, downTime, eventTime, x, y);
            sleep(16);
        }
        // Hold still for a moment before lifting the finger: this lets the VelocityTracker
        // decay to ~0 so lists do not start a fling. Without it a fast synthetic swipe keeps
        // scrolling for another screen or two and the captured frames no longer overlap enough
        // to be stitched.
        long holdStart = downTime + durationMs;
        int holdSteps = 5;
        for (int step = 1; step <= holdSteps; step++) {
            ok &= send(MotionEvent.ACTION_MOVE, downTime, holdStart + step * 40L, x, toY);
            sleep(40);
        }
        ok &= send(MotionEvent.ACTION_UP, downTime, holdStart + holdSteps * 40L + 20L, x, toY);
        return ok;
    }

    private boolean send(int action, long downTime, long eventTime, float x, float y) {
        MotionEvent event = null;
        try {
            event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            Object result = injectInputEvent.invoke(inputManager, event, INJECT_MODE_ASYNC);
            return !(result instanceof Boolean) || (Boolean) result;
        } catch (Throwable throwable) {
            ModuleLog.w("inject " + action + " failed: " + throwable);
            return false;
        } finally {
            if (event != null) {
                event.recycle();
            }
        }
    }

    static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    String failureReason() {
        return failure;
    }
}
