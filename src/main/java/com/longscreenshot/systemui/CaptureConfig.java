// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

/** Tuning knobs for one long-screenshot session. */
final class CaptureConfig {

    /** How far the finger travels in one scroll gesture (px). */
    final int swipeDistance;
    /** Duration of a single swipe gesture (ms). */
    final int swipeDurationMs;
    /** Time to wait for the fling/scroll to settle before the next capture (ms). */
    final int settleMs;
    /** Minimum number of freshly revealed rows that still counts as "content moved". */
    final int minNewContent;
    /** How many identical frames in a row mean "we reached the bottom". */
    final int stableRounds;
    /** Maximum number of captured frames (safety net). */
    final int maxFrames;
    /** Hard cap for the stitched bitmap height (memory safety). */
    final int maxCompositeHeight;
    /** Maximum number of downward swipes used to scroll back to the top. */
    final int scrollToTopRounds;
    /**
     * Whether to try to scroll back to the very top before capturing. Disabled by default:
     * a downward drag on an already-top page can trigger pull-to-refresh inside the captured
     * app, so we capture from the current viewport (like the platform's own scroll capture,
     * which only walks downwards from what the user is looking at).
     */
    final boolean scrollToTopFirst;
    /** Absolute session time budget (ms). */
    final long sessionBudgetMs;

    private CaptureConfig(int swipeDistance, int swipeDurationMs, int settleMs, int minNewContent,
                          int stableRounds, int maxFrames, int maxCompositeHeight,
                          int scrollToTopRounds, boolean scrollToTopFirst, long sessionBudgetMs) {
        this.swipeDistance = swipeDistance;
        this.swipeDurationMs = swipeDurationMs;
        this.settleMs = settleMs;
        this.minNewContent = minNewContent;
        this.stableRounds = stableRounds;
        this.maxFrames = maxFrames;
        this.maxCompositeHeight = maxCompositeHeight;
        this.scrollToTopRounds = scrollToTopRounds;
        this.scrollToTopFirst = scrollToTopFirst;
        this.sessionBudgetMs = sessionBudgetMs;
    }

    static CaptureConfig create(int screenWidth, int screenHeight) {
        int swipe = Math.max(240, (int) (screenHeight * 0.34f));
        // The stitched image must stay below the GPU's maximum layer/texture size, because
        // SystemUI exports the preview through HardwareRenderer.createHardwareBitmap(renderNode,
        // w, h): above that size the hardware bitmap cannot be created and the saved PNG comes
        // out completely black (the preview itself still scales fine, which makes the bug look
        // like a save-only problem). Adreno 7xx (this device) reports 16384, so keep a margin.
        int gpuMaxLayer = 16000;
        // RGB_565 rows cost screenWidth * 2 bytes: ~39 MiB at 16000 rows on a 1220 px wide
        // display; the final crop temporarily doubles that, which is still fine for SystemUI's
        // heap and the session aborts gracefully on OOM.
        int budgetBytes = 40 * 1024 * 1024;
        int byMemory = budgetBytes / Math.max(1, screenWidth * 2);
        int maxComposite = Math.max(6000, Math.min(gpuMaxLayer, byMemory));
        return new CaptureConfig(
                swipe,
                320,
                600,
                12,
                2,
                20,
                maxComposite,
                5,
                false,
                120_000L);
    }

    /**
     * Bottom of the "safe band" used for stitching, in screen pixels.
     *
     * <p>Only rows above this line are ever appended to the long image. Putting it around the
     * middle of the viewport keeps an app's bottom bar / tab bar / floating buttons (which are
     * fixed while the content scrolls) out of the stitched content, so they cannot be repeated
     * in the middle of the image. Whatever is left below the line is taken once from the last
     * frame at the very end.</p>
     */
    static int safeBandBottom(int bandTop, int screenHeight) {
        int usable = Math.max(1, screenHeight - bandTop);
        // 55% of the usable height: comfortably away from any bottom bar, still leaving a large
        // enough matching band (~1400 px on a 1220x2712 display).
        return bandTop + usable * 55 / 100;
    }

    int swipeX(int screenWidth) {
        return screenWidth / 2;
    }

    int swipeFromY(int screenHeight) {
        return (int) (screenHeight * 0.72f);
    }

    int swipeToY(int screenHeight) {
        return (int) (screenHeight * 0.30f);
    }
}
