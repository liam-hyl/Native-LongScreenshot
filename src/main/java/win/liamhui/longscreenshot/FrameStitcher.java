// SPDX-License-Identifier: GPL-3.0-only

package win.liamhui.longscreenshot;

import android.graphics.Bitmap;

/**
 * Stitches captured frames into one long image.
 *
 * <p>This keeps the core idea of the original project's {@code FrameComposerImpl} — detect the
 * overlap between consecutive frames and append only the newly revealed rows — with three
 * fixes that matter on real devices:</p>
 * <ul>
 *   <li>the offset search is bounded by the distance we actually scrolled, and row signatures
 *       replace per-pixel {@code getPixel} scans (the original brute force was far too slow);</li>
 *   <li>fixed elements are handled: the status bar appears once at the top, an app's bottom
 *       toolbar / tab bar is detected after the first swipe and appears once at the bottom,
 *       exactly like the platform's scroll-capture result;</li>
 *   <li>memory is bounded: rows are appended into one pre-allocated bitmap whose config follows
 *       the captured frames ({@code ARGB_8888}, {@code RGB_565} only for 565 frames or when the
 *       8888 allocation fails) and only the previous frame is kept for matching.</li>
 * </ul>
 */
final class FrameStitcher {

    /** No new content: either the page does not scroll or we reached the bottom. */
    static final int STEP_NO_MOVE = -1;
    /** Content changed, but the frames share too little to be aligned (scroll overshoot). */
    static final int STEP_TOO_FAR = -2;

    /** Leave at least this many rows of overlap for the matcher. */
    private static final int MIN_OVERLAP_ROWS = 40;

    private final int width;
    private final int height;
    private final int bandTop;
    private final int bandBottom;
    private final CaptureConfig config;
    private final FrameReader reader;
    private final CompositeBuffer buffer;

    private FrameSignature previous;
    private Bitmap lastFrame;
    private int expectedStep;
    private int lastMovedRows;
    private boolean everMoved;
    private Bitmap firstFrame;
    private int effectiveBottom;
    private boolean started;
    private int appendedRows;

    FrameStitcher(int width, int height, int bandTop, int bandBottom, CaptureConfig config,
                  Bitmap.Config frameConfig) {
        this.width = width;
        this.height = height;
        this.bandTop = bandTop;
        this.bandBottom = bandBottom;
        this.config = config;
        this.reader = new FrameReader(width, height, bandTop, bandBottom);
        this.buffer = new CompositeBuffer(width, config.maxCompositeHeight, frameConfig);
        this.expectedStep = config.swipeDistance;
        this.effectiveBottom = bandBottom;
    }

    int bandHeight() {
        return bandBottom - bandTop;
    }

    int remaining() {
        return buffer.remaining();
    }

    /** Expected scroll distance; reduced by the orchestrator when a scroll overshoots. */
    void setExpectedStep(int pixels) {
        this.expectedStep = Math.max(200, pixels);
    }

    /** Rows that changed between the previous and the last frame (diagnostics). */
    int lastMovedRows() {
        return lastMovedRows;
    }

    /** True when at least one captured frame really showed new content. */
    boolean everMoved() {
        return everMoved;
    }

    int appendedRows() {
        return appendedRows;
    }

    boolean started() {
        return started;
    }

    /**
     * Stores frame 0 without drawing it yet: the first successful scroll tells us whether the
     * app has a fixed bottom bar that must not be repeated in the middle of the image.
     */
    void start(Bitmap frame) {
        if (frame == null) {
            return;
        }
        FrameSignature signature = reader.read(frame);
        if (signature == null) {
            frame.recycle();
            return;
        }
        firstFrame = frame;
        previous = signature;
    }

    /**
     * Feeds one frame captured after a scroll. Takes ownership of {@code frame}.
     *
     * @return detected scroll offset, or -1 when there is no new content
     */
    int step(Bitmap frame) {
        if (frame == null) {
            return STEP_NO_MOVE;
        }
        FrameSignature signature = reader.read(frame);
        if (signature == null) {
            frame.recycle();
            return STEP_NO_MOVE;
        }
        if (previous == null || (!started && firstFrame == null)) {
            // Before the first append we need the pending frame 0; afterwards it has been
            // recycled and only `previous` matters. (Checking firstFrame unconditionally used to
            // end every capture after a single screen.)
            frame.recycle();
            return STEP_NO_MOVE;
        }
        lastMovedRows = RowMatcher.movedRowCount(previous, signature);
        int maxNew = Math.max(config.minNewContent, bandHeight() - MIN_OVERLAP_ROWS);
        int offset = RowMatcher.findOffset(previous, signature, expectedStep,
                config.minNewContent, maxNew);
        if (offset < config.minNewContent) {
            if (!RowMatcher.hasMovement(previous, signature)) {
                frame.recycle();
                return STEP_NO_MOVE;
            }
            // The page scrolled, but too far for the two frames to overlap enough (typically a
            // fling that slipped through). Continue from this frame: either replace the pending
            // first frame, or use it as the new baseline for the rows that follow.
            everMoved = true;
            ModuleLog.w("moved but unmatched: movedRows=" + lastMovedRows
                    + " bestOffset=" + RowMatcher.lastBestOffset
                    + " bestMismatch=" + String.format("%.3f", RowMatcher.lastBestMismatch));
            if (!started) {
                recycleFirst();
                firstFrame = frame;
            } else {
                retain(frame);
            }
            previous = signature;
            return STEP_TOO_FAR;
        }
        everMoved = true;
        if (!started) {
            // `effectiveBottom` is the middle "safe line": rows below it (bottom bars, tab bars,
            // floating widgets) are never appended, they are taken once from the last frame.
            buffer.appendFull(firstFrame, effectiveBottom);
            recycleFirst();
            started = true;
        }
        int rows = buffer.appendBand(frame, effectiveBottom - offset, effectiveBottom);
        if (rows <= 0) {
            frame.recycle();
            return STEP_NO_MOVE;
        }
        appendedRows += rows;
        previous = signature;
        retain(frame);
        return offset;
    }

    /** Releases every bitmap still held by this stitcher (used when a session is abandoned). */
    void release() {
        recycleFirst();
        recycleLast();
        buffer.recycle();
        previous = null;
    }

    /** Appends the fixed bottom region of the last frame and returns the final bitmap. */
    Bitmap finish() {
        if (!started) {
            // Nothing scrolled; the caller normally restores the original preview instead.
            if (firstFrame != null) {
                buffer.appendFull(firstFrame, bandBottom);
                recycleFirst();
                started = true;
            } else {
                buffer.recycle();
                recycleLast();
                return null;
            }
        }
        if (lastFrame != null && effectiveBottom < height) {
            buffer.appendBand(lastFrame, effectiveBottom, height);
        }
        int total = buffer.usedRows();
        if (total <= 0) {
            buffer.recycle();
            recycleLast();
            return null;
        }
        ModuleLog.i("stitched " + width + "x" + total + " (content rows=" + appendedRows + ")");
        Bitmap result = buffer.toBitmap(total);
        recycleLast();
        previous = null;
        return result;
    }

    private void retain(Bitmap frame) {
        if (lastFrame != null && lastFrame != frame) {
            lastFrame.recycle();
        }
        lastFrame = frame;
    }

    private void recycleFirst() {
        if (firstFrame != null) {
            firstFrame.recycle();
            firstFrame = null;
        }
    }

    private void recycleLast() {
        if (lastFrame != null) {
            lastFrame.recycle();
            lastFrame = null;
        }
    }
}
