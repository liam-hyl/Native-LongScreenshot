// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import java.lang.reflect.Method;

/**
 * Brings the preview task back to the front after the capture finished.
 *
 * <p>Android 17 renamed the client call in some builds ({@code moveTaskToFront} vs
 * {@code moveRootTaskToFront}), so every plausible name/arity is tried and the available
 * {@code *ToFront} methods are logged once for diagnostics.</p>
 */
final class Tasks {

    private static boolean loggedCandidates;

    private Tasks() {
    }

    static boolean moveTaskToFront(int taskId) {
        if (taskId < 0) {
            return false;
        }
        try {
            Class<?> activityTaskManager = Class.forName("android.app.ActivityTaskManager");
            Object service = activityTaskManager.getMethod("getService").invoke(null);
            if (service == null) {
                return false;
            }
            Method[] methods = service.getClass().getMethods();
            if (!loggedCandidates) {
                loggedCandidates = true;
                StringBuilder names = new StringBuilder();
                for (Method method : methods) {
                    String name = method.getName();
                    if (!name.contains("ToFront")) {
                        continue;
                    }
                    names.append(name).append('(');
                    Class<?>[] types = method.getParameterTypes();
                    for (int i = 0; i < types.length; i++) {
                        if (i > 0) {
                            names.append(',');
                        }
                        names.append(types[i].getSimpleName());
                    }
                    names.append(") ");
                }
                ModuleLog.i("task-front methods: " + names);
            }
            boolean invoked = tryInvoke(methods, service, "moveTaskToFront", taskId);
            if (!invoked) {
                invoked = tryInvoke(methods, service, "moveRootTaskToFront", taskId);
            }
            if (!invoked) {
                ModuleLog.w("no usable moveTaskToFront/moveRootTaskToFront on "
                        + service.getClass().getName());
            }
            return invoked;
        } catch (Throwable throwable) {
            ModuleLog.w("moveTaskToFront failed: " + throwable);
            return false;
        }
    }

    private static boolean tryInvoke(Method[] methods, Object service, String name, int taskId) {
        for (Method method : methods) {
            if (!name.equals(method.getName())) {
                continue;
            }
            Object[] args = buildArgs(method.getParameterTypes(), taskId);
            if (args == null) {
                continue;
            }
            try {
                method.setAccessible(true);
                method.invoke(service, args);
                ModuleLog.i("brought preview task to front via " + name + "/" + args.length);
                return true;
            } catch (Throwable throwable) {
                ModuleLog.w(name + " threw: " + throwable);
            }
        }
        return false;
    }

    /** Builds the arguments for the supported signatures. */
    private static Object[] buildArgs(Class<?>[] types, int taskId) {
        // Android 16/17 shape:
        //   moveTaskToFront(IApplicationThread caller, String callingPackage,
        //                   int taskId, int flags, Bundle options)
        if (types.length == 5
                && "android.app.IApplicationThread".equals(types[0].getName())
                && types[1] == String.class
                && types[2] == int.class
                && types[3] == int.class) {
            return new Object[]{null, StopChannel.SYSTEMUI_PACKAGE, taskId, 0, null};
        }
        // Older shapes: (int taskId, int flags[, Bundle options] [, ...]).
        if (types.length < 2 || types.length > 4 || types[0] != int.class) {
            return null;
        }
        Object[] args = new Object[types.length];
        args[0] = taskId;
        for (int i = 1; i < types.length; i++) {
            Class<?> type = types[i];
            if (type == int.class) {
                args[i] = 0;
            } else if (type == boolean.class) {
                args[i] = false;
            } else if (type == Integer.class) {
                args[i] = Integer.valueOf(0);
            } else {
                args[i] = null; // Bundle options
            }
        }
        return args;
    }
}
