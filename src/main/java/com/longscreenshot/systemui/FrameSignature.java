// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

/**
 * Down-sampled fingerprint of one frame's scrollable band.
 *
 * <p>For every row we keep 16 quantised sample pixels (16 * 4 bytes per row -> ~170 KB per
 * frame on this device) and a 64-bit hash. That is all the matcher needs, so the full frame
 * pixel buffer never has to be kept around between frames.</p>
 *
 * <p>Deliberately free of {@code android.*} imports so it can be unit tested on the JVM.</p>
 */
public final class FrameSignature {

    public static final int PROFILE_COLS = 16;
    static final int QUANT_SHIFT = 3;

    public final int width;
    public final int height;
    public final int bandTop;
    public final int bandBottom;
    public final int[] sampleX = new int[PROFILE_COLS];
    /** {@code (bandBottom - bandTop) * PROFILE_COLS} quantised RGB values. */
    public final int[] profile;
    public final long[] rowSig;

    private FrameSignature(int width, int height, int bandTop, int bandBottom) {
        this.width = width;
        this.height = height;
        this.bandTop = bandTop;
        this.bandBottom = bandBottom;
        int rows = bandBottom - bandTop;
        this.profile = new int[rows * PROFILE_COLS];
        this.rowSig = new long[rows];
        for (int i = 0; i < PROFILE_COLS; i++) {
            sampleX[i] = (int) ((long) width * (2L * i + 1) / (2L * PROFILE_COLS));
            if (sampleX[i] >= width) {
                sampleX[i] = width - 1;
            }
        }
    }

    /**
     * @param pixels row-major ARGB pixels, at least {@code width * height} entries
     */
    public static FrameSignature capture(int[] pixels, int width, int height,
                                         int bandTop, int bandBottom) {
        if (pixels == null || width <= 0 || height <= 0 || pixels.length < width * height) {
            throw new IllegalArgumentException("invalid pixel buffer");
        }
        int top = clamp(bandTop, 0, height - 1);
        int bottom = clamp(bandBottom, top + 1, height);
        FrameSignature signature = new FrameSignature(width, height, top, bottom);
        for (int y = top; y < bottom; y++) {
            int row = y - top;
            int base = y * width;
            int profileBase = row * PROFILE_COLS;
            long hash = 0x9E3779B97F4A7C15L;
            for (int i = 0; i < PROFILE_COLS; i++) {
                int quantised = quantise(pixels[base + signature.sampleX[i]]);
                signature.profile[profileBase + i] = quantised;
                hash ^= quantised;
                hash *= 0x100000001B3L;
                hash ^= hash >>> 29;
            }
            signature.rowSig[row] = hash;
        }
        return signature;
    }

    public int bandHeight() {
        return bandBottom - bandTop;
    }

    static int quantise(int argb) {
        int red = (argb >> 16) & 0xFF;
        int green = (argb >> 8) & 0xFF;
        int blue = argb & 0xFF;
        return ((red >> QUANT_SHIFT) << 10) | ((green >> QUANT_SHIFT) << 5) | (blue >> QUANT_SHIFT);
    }

    private static int clamp(int value, int min, int max) {
        return value < min ? min : (value > max ? max : value);
    }
}
