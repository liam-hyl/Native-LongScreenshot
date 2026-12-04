// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.graphics.Bitmap;

/** Converts a captured frame into a {@link FrameSignature} using one reusable pixel buffer. */
final class FrameReader {

    private final int width;
    private final int height;
    private final int bandTop;
    private final int bandBottom;
    private int[] pixels;

    FrameReader(int width, int height, int bandTop, int bandBottom) {
        this.width = width;
        this.height = height;
        this.bandTop = bandTop;
        this.bandBottom = bandBottom;
    }

    FrameSignature read(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return null;
        }
        if (bitmap.getWidth() != width || bitmap.getHeight() != height) {
            ModuleLog.w("frame size mismatch: expected " + width + "x" + height
                    + ", got " + bitmap.getWidth() + "x" + bitmap.getHeight());
            return null;
        }
        if (pixels == null) {
            pixels = new int[width * height];
        }
        try {
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        } catch (Throwable throwable) {
            ModuleLog.e("getPixels failed", throwable);
            return null;
        }
        return FrameSignature.capture(pixels, width, height, bandTop, bandBottom);
    }
}
