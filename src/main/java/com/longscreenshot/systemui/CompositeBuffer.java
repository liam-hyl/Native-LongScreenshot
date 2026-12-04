// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;

/**
 * Incrementally assembled long screenshot.
 *
 * <p>A single {@code RGB_565} bitmap of {@code width x maxHeight} is allocated up front (about
 * 29 MB for 1220 x 12000) and rows are copied in as they are discovered; that keeps the memory
 * peak far lower than keeping every frame around. RGB_565 halves the footprint and is what the
 * original project used as well.</p>
 */
final class CompositeBuffer {

    private final Bitmap bitmap;
    private final Canvas canvas;
    private final int width;
    private final Rect source = new Rect();
    private final Rect destination = new Rect();
    private int usedRows;

    CompositeBuffer(int width, int maxHeight) {
        this.width = width;
        this.bitmap = Bitmap.createBitmap(width, maxHeight, Bitmap.Config.RGB_565);
        this.canvas = new Canvas(bitmap);
    }

    int usedRows() {
        return usedRows;
    }

    int remaining() {
        return bitmap.getHeight() - usedRows;
    }

    int maxHeight() {
        return bitmap.getHeight();
    }

    Bitmap raw() {
        return bitmap;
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
        Bitmap cropped = Bitmap.createBitmap(bitmap, 0, 0, width, rows);
        recycle();
        return cropped;
    }

    void recycle() {
        if (!bitmap.isRecycled()) {
            bitmap.recycle();
        }
    }
}
