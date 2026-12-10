// SPDX-License-Identifier: GPL-3.0-only

package win.liamhui.longscreenshot;

import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;

/**
 * Probes the GPU limit that matters for saving long screenshots.
 *
 * <p>SystemUI exports the preview through
 * {@code HardwareRenderer.createHardwareBitmap(renderNode, w, h)}, which needs a hardware bitmap
 * of the cropped size. That allocation is bounded by the GPU maximum texture size
 * ({@code GL_MAX_TEXTURE_SIZE}); a taller layer cannot be created and the exported PNG is fully
 * black while the on-screen preview still looks fine.</p>
 *
 * <p>Instead of hard-coding a vendor-specific number, the module creates a throw-away EGL
 * pbuffer context once and asks the driver. If probing fails (no EGL, headless, ...), a
 * conservative 16000 px fallback is used.</p>
 */
final class GpuLimits {

    /** Fallback when the probe fails: the usual 16384 limit minus a margin. */
    private static final int FALLBACK_MAX_TEXTURE = 16000;
    /** Keep the stitched layer clearly below the driver limit. */
    private static final int MARGIN = 512;

    private static volatile int cachedTextureSize = -1;
    private static volatile Bitmap.Config cachedFrameConfig;
    private static volatile String cachedColorSpace;
    private static volatile boolean frameLogged;

    private GpuLimits() {
    }

    /** Maximum stitched height that can still be exported, in pixels. */
    static int maxExportHeight() {
        int textureSize = maxTextureSize();
        int cap = textureSize - MARGIN;
        return Math.max(2048, cap);
    }

    /**
     * Records the format of the first captured frame once per process and logs everything that
     * differs between devices in one line: model, SDK, GPU texture limit, export cap, capture API,
     * frame config and its color space.
     */
    static void noteFrame(Bitmap frame, String captureApi) {
        if (frame == null) {
            return;
        }
        synchronized (GpuLimits.class) {
            if (frameLogged) {
                return;
            }
            frameLogged = true;
            cachedFrameConfig = frame.getConfig() == Bitmap.Config.RGB_565
                    ? Bitmap.Config.RGB_565
                    : Bitmap.Config.ARGB_8888;
            cachedColorSpace = colorSpaceName(frame);
            ModuleLog.i("device: " + Build.MANUFACTURER + " " + Build.MODEL
                    + " (" + Build.DEVICE + ") sdk=" + Build.VERSION.SDK_INT
                    + " gpuMaxTexture=" + maxTextureSize()
                    + " maxStitchedHeight=" + maxExportHeight()
                    + " api=" + captureApi
                    + " frame=" + cachedFrameConfig
                    + " cs=" + cachedColorSpace);
        }
    }

    /** Bitmap config of the captured frames; {@code ARGB_8888} until the first frame is seen. */
    static Bitmap.Config frameConfig() {
        Bitmap.Config config = cachedFrameConfig;
        return config != null ? config : Bitmap.Config.ARGB_8888;
    }

    private static String colorSpaceName(Bitmap bitmap) {
        try {
            android.graphics.ColorSpace space = bitmap.getColorSpace();
            return space != null ? space.getName() : "null";
        } catch (Throwable throwable) {
            return "?";
        }
    }

    static int maxTextureSize() {
        int value = cachedTextureSize;
        if (value > 0) {
            return value;
        }
        synchronized (GpuLimits.class) {
            if (cachedTextureSize > 0) {
                return cachedTextureSize;
            }
            int probed = probe();
            if (probed <= 0) {
                ModuleLog.w("GPU probe failed (reason above), falling back to GL_MAX_TEXTURE_SIZE="
                        + FALLBACK_MAX_TEXTURE);
                probed = FALLBACK_MAX_TEXTURE;
            } else {
                ModuleLog.i("GPU probe ok: GL_MAX_TEXTURE_SIZE=" + probed
                        + " -> max stitched height=" + (probed - MARGIN));
            }
            cachedTextureSize = probed;
            return probed;
        }
    }

    private static int probe() {
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (display == null || display == EGL14.EGL_NO_DISPLAY) {
            return -1;
        }
        int[] version = new int[2];
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            return -1;
        }
        EGLContext context = null;
        EGLSurface surface = null;
        try {
            int[] configAttributes = new int[]{
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] configCount = new int[1];
            if (!EGL14.eglChooseConfig(display, configAttributes, 0, configs, 0, 1,
                    configCount, 0) || configCount[0] <= 0) {
                return -1;
            }
            int[] contextAttributes = new int[]{
                    EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE
            };
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                    contextAttributes, 0);
            if (context == null || context == EGL14.EGL_NO_CONTEXT) {
                return -1;
            }
            int[] surfaceAttributes = new int[]{
                    EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE
            };
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttributes, 0);
            if (surface == null || surface == EGL14.EGL_NO_SURFACE) {
                return -1;
            }
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                return -1;
            }
            int[] value = new int[1];
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, value, 0);
            return value[0];
        } catch (Throwable throwable) {
            ModuleLog.w("GPU probe threw: " + throwable);
            return -1;
        } finally {
            try {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT);
            } catch (Throwable ignored) {
                // best effort
            }
            if (surface != null && surface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(display, surface);
            }
            if (context != null && context != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(display, context);
            }
            // Do NOT call eglTerminate: this process' RenderThread shares the same EGL display.
        }
    }
}
