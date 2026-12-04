// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.graphics.Bitmap;

/** Small bitmap helpers. */
final class Bitmaps {

    private Bitmaps() {
    }

    /**
     * {@code ScreenshotHardwareBuffer#asBitmap()} returns a GPU (hardware) bitmap whose pixels
     * cannot be read with {@link Bitmap#getPixels}. Stitching and offset matching need a
     * software bitmap, so convert once per frame.
     */
    static Bitmap toSoftware(Bitmap bitmap) {
        if (bitmap == null || bitmap.getConfig() != Bitmap.Config.HARDWARE) {
            return bitmap;
        }
        Bitmap copy = bitmap.copy(Bitmap.Config.ARGB_8888, false);
        return copy != null ? copy : bitmap;
    }

    /** Rough check for an all-black frame (secure window or failed capture). */
    static boolean looksBlank(Bitmap bitmap) {
        if (bitmap == null) {
            return true;
        }
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int stepX = Math.max(1, width / 12);
        int stepY = Math.max(1, height / 24);
        int min = 255;
        int max = 0;
        for (int y = 0; y < height; y += stepY) {
            for (int x = 0; x < width; x += stepX) {
                int pixel = bitmap.getPixel(x, y);
                int luminance = (((pixel >> 16) & 0xFF) + ((pixel >> 8) & 0xFF) + (pixel & 0xFF)) / 3;
                min = Math.min(min, luminance);
                max = Math.max(max, luminance);
            }
        }
        return max <= 24;
    }
}
