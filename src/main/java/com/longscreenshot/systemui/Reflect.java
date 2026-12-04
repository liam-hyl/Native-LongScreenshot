// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tiny reflection cache.
 *
 * <p>Everything the module touches inside SystemUI is reached through reflection so that
 * the module keeps working (or fails gracefully) when SystemUI is rebuilt with a new
 * version; class/method names are verified against the on-device SystemUI.apk.</p>
 */
final class Reflect {

    private static final ConcurrentHashMap<String, Field> FIELDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Method> METHODS = new ConcurrentHashMap<>();

    private Reflect() {
    }

    static Field field(Class<?> type, String name) {
        String key = type.getName() + '#' + name;
        Field cached = FIELDS.get(key);
        if (cached != null) {
            return cached;
        }
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                FIELDS.put(key, field);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    static Object get(Object target, String name) {
        if (target == null) {
            return null;
        }
        Field field = field(target.getClass(), name);
        if (field == null) {
            return null;
        }
        try {
            return field.get(target);
        } catch (Throwable throwable) {
            ModuleLog.w("Reflect.get(" + name + ") failed: " + throwable);
            return null;
        }
    }

    static boolean set(Object target, String name, Object value) {
        if (target == null) {
            return false;
        }
        Field field = field(target.getClass(), name);
        if (field == null) {
            ModuleLog.w("Reflect.set(" + name + ") failed: no such field on " + target.getClass().getName());
            return false;
        }
        try {
            field.set(target, value);
            return true;
        } catch (Throwable throwable) {
            ModuleLog.w("Reflect.set(" + name + ") failed: " + throwable);
            return false;
        }
    }

    static Method method(Class<?> type, String name, Class<?>... parameterTypes) {
        StringBuilder key = new StringBuilder(type.getName()).append('#').append(name);
        for (Class<?> parameterType : parameterTypes) {
            key.append(',').append(parameterType.getName());
        }
        String cacheKey = key.toString();
        Method cached = METHODS.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        try {
            Method method = type.getMethod(name, parameterTypes);
            method.setAccessible(true);
            METHODS.put(cacheKey, method);
            return method;
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    static Method methodByName(Object target, String name, int parameterCount, Class<?> lastType) {
        if (target == null) {
            return null;
        }
        for (Method candidate : target.getClass().getMethods()) {
            if (!name.equals(candidate.getName())) {
                continue;
            }
            Class<?>[] types = candidate.getParameterTypes();
            if (types.length != parameterCount) {
                continue;
            }
            if (lastType != null && types[types.length - 1] != lastType) {
                continue;
            }
            candidate.setAccessible(true);
            return candidate;
        }
        return null;
    }
}
