// SPDX-License-Identifier: GPL-3.0-only

package win.liamhui.longscreenshot;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;

/**
 * Incrementally assembled long screenshot.
 *
 * <p>A single bitmap of {@code width x maxHeight} is allocated up front and rows are copied in as
 * they are discovered; that keeps the memory peak far lower than keeping every frame around. The
 * buffer config follows the captured frames: {@code ARGB_8888} frames stay 8888, {@code RGB_565}
 * frames stay 565. Down-converting 8888 frames to 565 would shift some light grays towards green
 * ({@code RGB_565} has 5/6/5 bits), which is visible on large near-white surfaces. 565 is also the
 * fallback when the 8888 allocation fails.</p>
 */
final class CompositeBuffer {

    private final Bitmap bitmap;
    private final Canvas canvas;
    private final Bitmap.Config config;
    private final int width;
    private final Rect source = new Rect();
    private final Rect destination = new Rect();
    private int usedRows;

    CompositeBuffer(int width, int maxHeight, Bitmap.Config frameConfig) {
        this.width = width;
        Bitmap.Config chosen = frameConfig == Bitmap.Config.RGB_565
                ? Bitmap.Config.RGB_565
                : Bitmap.Config.ARGB_8888;
        Bitmap created;
        try {
            created = Bitmap.createBitmap(width, maxHeight, chosen);
        } catch (OutOfMemoryError error) {
            if (chosen == Bitmap.Config.RGB_565) {
                throw error;
            }
            ModuleLog.w("ARGB_8888 composite failed (" + error + "), falling back to RGB_565");
            chosen = Bitmap.Config.RGB_565;
            created = Bitmap.createBitmap(width, maxHeight, chosen);
        }
        this.bitmap = created;
        this.config = chosen;
        this.canvas = new Canvas(bitmap);
        ModuleLog.i("composite buffer " + width + "x" + maxHeight + " " + chosen
                + " (frames " + frameConfig + ")");
    }

    Bitmap.Config config() {
        return config;
    }

    int usedRows() {
        return usedRows;
    }

    int remaining() {
        return bitmap.getHeight() - usedRows;
    }

    /** Draws the first frame from row 0 up to {@code bottom} (status bar included once). */
    void appendFull(Bitmap frame, int bottom) {
        int rows = Math.min(Math.min(bottom, frame.getHeight()), bitmap.getHeight());
        if (rows <= 0) {
            return;
        }
        source.set(0, 0, width, rows);
        destination.set(0, 0, width, rows);
        canvas.drawBitmap(frame, source, destination, null);
        usedRows = rows;
    }

    /**
     * Appends the rows {@code [fromY, toY)} of {@code frame}. Returns the number of rows that
     * actually fit.
     */
    int appendBand(Bitmap frame, int fromY, int toY) {
        int start = Math.max(0, fromY);
        int end = Math.min(toY, frame.getHeight());
        int rows = Math.min(end - start, remaining());
        if (rows <= 0) {
            return 0;
        }
        source.set(0, start, width, start + rows);
        destination.set(0, usedRows, width, usedRows + rows);
        canvas.drawBitmap(frame, source, destination, null);
        usedRows += rows;
        return rows;
    }

    /** Crops to {@code totalRows}; the buffer is released afterwards. */
    Bitmap toBitmap(int totalRows) {
        int rows = Math.min(totalRows, bitmap.getHeight());
        if (rows <= 0) {
            recycle();
            return null;
        }
        if (rows >= bitmap.getHeight()) {
            return bitmap;
        }
        Bitmap cropped;
        try {
            cropped = Bitmap.createBitmap(bitmap, 0, 0, width, rows);
        } catch (OutOfMemoryError error) {
            ModuleLog.e("cropping the composite failed (" + error + ")");
            recycle();
            return null;
        }
        recycle();
        return cropped;
    }

    void recycle() {
        if (!bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }
}
