// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

/**
 * JVM unit tests for the pure-Java offset matcher (no Android classes involved).
 *
 * <p>Run with {@code tools/build.sh}, which compiles {@link FrameSignature} and
 * {@link RowMatcher} without the Android boot classpath and executes this harness.</p>
 */
public final class RowMatcherTest {

    private static int failures;

    private RowMatcherTest() {
    }

    public static void main(String[] args) {
        scrollDetectedExactly();
        scrollDetectedWithFlingVariance();
        fixedHeaderIsIgnored();
        fixedBottomBarIsDetected();
        noiseIsTolerated();
        sameContentDetection();
        unrelatedFramesGiveNoMatch();
        staticFrameGivesNoOffset();
        overshootIsDetectedAsMovement();
        toleratesDynamicContent();

        if (failures > 0) {
            System.out.println("FAILURES: " + failures);
            System.exit(1);
        }
        System.out.println("ALL TESTS PASSED");
    }

    private static final int WIDTH = 200;
    private static final int HEIGHT = 1000;
    private static final int BAND_TOP = 50;
    private static final int BAND_BOTTOM = 950;

    /** Non-periodic per-pixel hash so no accidental alias between distant rows. */
    private static int colour(int contentRow, int x) {
        long value = contentRow * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL;
        value ^= value >>> 31;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        return (int) (value & 0xFFFFFF);
    }

    /** Builds a frame whose row y shows the content row (y + offset). */
    private static int[] frame(int offset) {
        int[] pixels = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            int contentRow = y + offset;
            for (int x = 0; x < WIDTH; x++) {
                pixels[y * WIDTH + x] = 0xFF000000 | colour(contentRow, x);
            }
        }
        return pixels;
    }

    /** Same as {@link #frame(int)} but the first {@code headerRows} band rows never move. */
    private static int[] frameWithFixedHeader(int offset, int headerRows) {
        int[] pixels = frame(offset);
        int[] header = frame(0);
        for (int y = 0; y < headerRows; y++) {
            System.arraycopy(header, y * WIDTH, pixels, y * WIDTH, WIDTH);
        }
        return pixels;
    }

    /** Same as {@link #frame(int)} but the last {@code footerRows} band rows never move. */
    private static int[] frameWithFixedFooter(int offset, int footerRows) {
        int[] pixels = frame(offset);
        int[] footer = frame(0);
        int start = BAND_BOTTOM - footerRows;
        for (int y = start; y < BAND_BOTTOM; y++) {
            System.arraycopy(footer, y * WIDTH, pixels, y * WIDTH, WIDTH);
        }
        return pixels;
    }

    private static int[] addNoise(int[] source, int amplitude) {
        int[] noisy = source.clone();
        for (int i = 0; i < noisy.length; i++) {
            int pixel = noisy[i];
            int red = clamp(((pixel >> 16) & 0xFF) + delta(i, amplitude));
            int green = clamp(((pixel >> 8) & 0xFF) + delta(i * 3 + 1, amplitude));
            int blue = clamp((pixel & 0xFF) + delta(i * 7 + 2, amplitude));
            noisy[i] = (pixel & 0xFF000000) | (red << 16) | (green << 8) | blue;
        }
        return noisy;
    }

    private static int delta(int seed, int amplitude) {
        int value = (seed * 1103515245 + 12345) & 0x7FFF;
        return value % (2 * amplitude + 1) - amplitude;
    }

    private static int clamp(int value) {
        return value < 0 ? 0 : (value > 255 ? 255 : value);
    }

    private static FrameSignature signature(int[] pixels) {
        return FrameSignature.capture(pixels, WIDTH, HEIGHT, BAND_TOP, BAND_BOTTOM);
    }

    private static void scrollDetectedExactly() {
        FrameSignature previous = signature(frame(0));
        FrameSignature current = signature(frame(200));
        int offset = RowMatcher.findOffset(previous, current, 200, 12, 900);
        check("scrollDetectedExactly", offset, 200);
    }

    private static void scrollDetectedWithFlingVariance() {
        FrameSignature previous = signature(frame(0));
        FrameSignature current = signature(frame(173));
        int offset = RowMatcher.findOffset(previous, current, 200, 12, 900);
        check("scrollDetectedWithFlingVariance", offset, 173);

        FrameSignature faster = signature(frame(260));
        int fasterOffset = RowMatcher.findOffset(previous, faster, 200, 12, 900);
        check("scrollDetectedWithFlingVariance(+30%)", fasterOffset, 260);
    }

    private static void fixedHeaderIsIgnored() {
        FrameSignature previous = signature(frameWithFixedHeader(0, 100));
        FrameSignature current = signature(frameWithFixedHeader(300, 100));
        int offset = RowMatcher.findOffset(previous, current, 300, 12, 900);
        check("fixedHeaderIsIgnored", offset, 300);
    }

    private static void fixedBottomBarIsDetected() {
        // Content scrolls by 300 px, but the last 80 rows of the band are a static toolbar.
        FrameSignature previous = signature(frameWithFixedFooter(0, 80));
        FrameSignature current = signature(frameWithFixedFooter(300, 80));
        int rows = RowMatcher.fixedSuffixRows(previous, current, 900 / 4);
        if (rows != 80) {
            fail("fixedBottomBarIsDetected", "expected 80 fixed rows but got " + rows);
        } else {
            System.out.println("ok   fixedBottomBarIsDetected -> 80");
        }
    }

    private static void noiseIsTolerated() {
        FrameSignature previous = signature(addNoise(frame(0), 3));
        FrameSignature current = signature(addNoise(frame(240), 3));
        int offset = RowMatcher.findOffset(previous, current, 240, 12, 900);
        check("noiseIsTolerated", offset, 240);
    }

    private static void sameContentDetection() {
        FrameSignature first = signature(frame(0));
        FrameSignature second = signature(frame(0));
        boolean same = RowMatcher.sameContent(first, second);
        if (!same) {
            fail("sameContentDetection", "expected identical content");
        }
        FrameSignature moved = signature(frame(120));
        if (RowMatcher.sameContent(first, moved)) {
            fail("sameContentDetection", "moved content reported as identical");
        }
    }

    private static void unrelatedFramesGiveNoMatch() {
        int[] first = new int[WIDTH * HEIGHT];
        int[] second = new int[WIDTH * HEIGHT];
        for (int i = 0; i < first.length; i++) {
            first[i] = (int) (0xFF000000 | ((i * 2654435761L >> 8) & 0xFFFFFF));
            second[i] = (int) (0xFF000000 | ((i * 40503L + 7) & 0xFFFFFF));
        }
        int offset = RowMatcher.findOffset(signature(first), signature(second), 200, 12, 900);
        if (offset != RowMatcher.NO_OFFSET) {
            fail("unrelatedFramesGiveNoMatch", "unexpected offset " + offset);
        }
    }

    private static void toleratesDynamicContent() {
        // 30% of the rows are "animated" (video/GIF/collapsing toolbar): the correct offset must
        // still win because every wrong offset is far worse.
        int[] previous = frame(0);
        int[] current = frame(240);
        int dynamicRows = (BAND_BOTTOM - BAND_TOP) * 30 / 100;
        for (int i = 0; i < dynamicRows; i++) {
            int y = BAND_TOP + i * 3;
            int[] replacement = frame(5000 + i);
            System.arraycopy(replacement, y * WIDTH, current, y * WIDTH, WIDTH);
        }
        int offset = RowMatcher.findOffset(signature(previous), signature(current), 240, 12, 900);
        check("toleratesDynamicContent", offset, 240);
    }

    private static void overshootIsDetectedAsMovement() {
        // The content jumped 870 px inside a 900 px band: less than the minimum overlap is
        // left, so no offset can be recovered, but the frames clearly moved.
        FrameSignature previous = signature(frame(0));
        FrameSignature current = signature(frame(870));
        int offset = RowMatcher.findOffset(previous, current, 200, 12, 900 - 40);
        if (offset != RowMatcher.NO_OFFSET) {
            fail("overshootIsDetectedAsMovement", "unexpected offset " + offset);
        }
        if (!RowMatcher.hasMovement(previous, current)) {
            fail("overshootIsDetectedAsMovement", "movement not detected");
        }
        System.out.println("ok   overshootIsDetectedAsMovement -> no offset, movement detected");
    }

    private static void staticFrameGivesNoOffset() {
        FrameSignature previous = signature(frame(0));
        FrameSignature same = signature(frame(0));
        int offset = RowMatcher.findOffset(previous, same, 200, 12, 900);
        if (offset >= 12) {
            fail("staticFrameGivesNoOffset", "unexpected offset " + offset);
        }
    }

    private static void check(String name, int actual, int expected) {
        if (actual != expected) {
            fail(name, "expected " + expected + " but got " + actual);
        } else {
            System.out.println("ok   " + name + " -> " + actual);
        }
    }

    private static void fail(String name, String message) {
        failures++;
        System.out.println("FAIL " + name + ": " + message);
    }
}
