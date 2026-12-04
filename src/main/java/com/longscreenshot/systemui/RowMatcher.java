// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

/**
 * Finds how far the content scrolled between two consecutive frames.
 *
 * <p>Model: the finger moves up by {@code dy} pixels, so {@code cur[row]} equals
 * {@code prev[row + dy]} for every row of the scrollable band. We score every candidate
 * offset around the injected swipe distance and keep the best one.</p>
 *
 * <p>Two details matter for real apps:</p>
 * <ul>
 *   <li>a <b>fixed header</b> (app bar, floating button, status bar remnant) shows identical
 *       pixels in both frames, so those rows are detected and excluded from scoring — otherwise
 *       they would bias the result towards offset 0;</li>
 *   <li>if almost no rows changed at all, the page did not move: we report
 *       {@link #NO_OFFSET}, which is exactly the "reached the bottom" signal the orchestrator
 *       needs.</li>
 * </ul>
 *
 * <p>Pure Java so the algorithm is unit tested outside of Android.</p>
 */
public final class RowMatcher {

    public static final int NO_OFFSET = -1;

    /** Diagnostics: best candidate seen by the last {@link #findOffset} call. */
    public static volatile int lastBestOffset = -1;
    /** Diagnostics: mismatch ratio of {@link #lastBestOffset} (0 = perfect). */
    public static volatile double lastBestMismatch = 1.0;

    /** A candidate offset needs at least this many overlapping rows. */
    private static final int MIN_OVERLAP_ROWS = 40;
    /**
     * Hard ceiling for a candidate: pages with a collapsing toolbar animation or a video/GIF can
     * legitimately differ on a large share of rows between two frames.
     */
    private static final double MAX_MISMATCH = 0.45;
    /** A candidate is accepted without further proof below this mismatch. */
    private static final double CONFIDENT_MISMATCH = 0.15;
    /** Otherwise the best candidate must beat every far-away candidate by this margin. */
    private static final double MIN_MARGIN = 0.10;
    /** Candidates closer than this to the best one are considered the same peak. */
    private static final int PEAK_RADIUS = 32;
    /** Two frames count as identical below this mismatch ratio. */
    private static final double SAME_CONTENT_MISMATCH = 0.02;
    /** How many rows of the band to sample while scoring. */
    private static final int SCORE_ROWS = 64;
    /** Below this many changed rows we treat the frame as "not scrolled". */
    private static final int MIN_MOVED_ROWS = 24;
    /** Scoring needs at least this many anchors after fixed rows are skipped. */
    private static final int MIN_ANCHORS = 6;

    private RowMatcher() {
    }

    /**
     * @param expected expected scroll distance in pixels (usually the injected swipe distance)
     * @param minNew   smallest offset that still counts as real movement
     * @return the detected offset in pixels, or {@link #NO_OFFSET}
     */
    public static int findOffset(FrameSignature prev, FrameSignature cur, int expected,
                                 int minNew, int maxNew) {
        if (prev == null || cur == null) {
            return NO_OFFSET;
        }
        if (prev.width != cur.width || prev.bandHeight() != cur.bandHeight()) {
            return NO_OFFSET;
        }
        int bandHeight = cur.bandHeight();
        boolean[] moved = movedRows(prev, cur);
        int movedCount = 0;
        for (boolean value : moved) {
            if (value) {
                movedCount++;
            }
        }
        if (movedCount < MIN_MOVED_ROWS) {
            return NO_OFFSET;
        }

        int cap = Math.min(maxNew, bandHeight - MIN_OVERLAP_ROWS);
        if (cap < minNew) {
            return NO_OFFSET;
        }
        lastBestOffset = NO_OFFSET;
        lastBestMismatch = 1.0;
        int window = Math.max(48, expected / 2);
        int low = Math.max(minNew, expected - window);
        int high = Math.min(cap, expected + window);
        int best = search(prev, cur, moved, low, high);
        if (best == NO_OFFSET) {
            // Fling can overshoot the injected distance by a lot; widen the search.
            best = search(prev, cur, moved, minNew, cap);
        }
        return best;
    }

    /**
     * True when two frames show exactly the same content (used to detect "already at the top"
     * and "reached the bottom").
     */
    public static boolean sameContent(FrameSignature prev, FrameSignature cur) {
        if (prev == null || cur == null) {
            return false;
        }
        if (prev.width != cur.width || prev.bandHeight() != cur.bandHeight()) {
            return false;
        }
        boolean[] moved = movedRows(prev, cur);
        int changed = 0;
        for (boolean value : moved) {
            if (value) {
                changed++;
            }
        }
        return (double) changed / moved.length <= SAME_CONTENT_MISMATCH;
    }

    /** Number of band rows that changed between the two frames (diagnostics). */
    public static int movedRowCount(FrameSignature prev, FrameSignature cur) {
        if (prev == null || cur == null
                || prev.width != cur.width || prev.bandHeight() != cur.bandHeight()) {
            return 0;
        }
        boolean[] moved = movedRows(prev, cur);
        int count = 0;
        for (boolean value : moved) {
            if (value) {
                count++;
            }
        }
        return count;
    }

    /** True when enough rows changed between the two frames for a scroll to have happened. */
    public static boolean hasMovement(FrameSignature prev, FrameSignature cur) {
        if (prev == null || cur == null
                || prev.width != cur.width || prev.bandHeight() != cur.bandHeight()) {
            return false;
        }
        int count = 0;
        int bandHeight = cur.bandHeight();
        for (int row = 0; row < bandHeight; row++) {
            if (!rowMatches(prev, row, cur, row)) {
                count++;
                if (count >= MIN_MOVED_ROWS) {
                    return true;
                }
            }
        }
        return false;
    }

    /** @return for every band row whether it changed between the two frames. */
    private static boolean[] movedRows(FrameSignature prev, FrameSignature cur) {
        int bandHeight = cur.bandHeight();
        boolean[] moved = new boolean[bandHeight];
        for (int row = 0; row < bandHeight; row++) {
            moved[row] = !rowMatches(prev, row, cur, row);
        }
        return moved;
    }

    /**
     * Detects a fixed element at the bottom of the viewport (an app's bottom toolbar, a tab bar,
     * a floating action bar). Those rows look identical in both frames even though the content
     * above them scrolled, exactly like the app bar at the top.
     *
     * @return number of identical rows at the end of the band, capped by {@code maxRows}
     */
    public static int fixedSuffixRows(FrameSignature prev, FrameSignature cur, int maxRows) {
        if (prev == null || cur == null) {
            return 0;
        }
        if (prev.width != cur.width || prev.bandHeight() != cur.bandHeight()) {
            return 0;
        }
        int bandHeight = cur.bandHeight();
        int limit = Math.min(Math.max(0, maxRows), bandHeight);
        int rows = 0;
        for (int i = 1; i <= limit; i++) {
            int row = bandHeight - i;
            if (rowMatches(prev, row, cur, row)) {
                rows++;
            } else {
                break;
            }
        }
        return rows;
    }

    private static int search(FrameSignature prev, FrameSignature cur, boolean[] moved,
                              int low, int high) {
        int count = high - low + 1;
        if (count <= 0) {
            return NO_OFFSET;
        }
        double[] scores = new double[count];
        int bestIndex = -1;
        double bestScore = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            double score = mismatch(prev, cur, moved, low + i);
            scores[i] = score;
            if (score < bestScore) {
                bestScore = score;
                bestIndex = i;
            }
        }
        if (bestIndex < 0) {
            return NO_OFFSET;
        }
        int bestOffset = low + bestIndex;
        if (bestScore < lastBestMismatch) {
            lastBestMismatch = bestScore;
            lastBestOffset = bestOffset;
        }
        if (bestScore > MAX_MISMATCH) {
            return NO_OFFSET;
        }
        if (bestScore <= CONFIDENT_MISMATCH) {
            return bestOffset;
        }
        // Ambiguous peaks are common on pages with an animated header: only accept the offset if
        // it clearly beats every candidate outside its own peak.
        double runnerUp = Double.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            if (Math.abs(low + i - bestOffset) <= PEAK_RADIUS) {
                continue;
            }
            if (scores[i] < runnerUp) {
                runnerUp = scores[i];
            }
        }
        if (runnerUp == Double.MAX_VALUE) {
            return bestOffset;
        }
        return runnerUp - bestScore >= MIN_MARGIN ? bestOffset : NO_OFFSET;
    }

    private static double mismatch(FrameSignature prev, FrameSignature cur, boolean[] moved, int dy) {
        int bandHeight = cur.bandHeight();
        int overlapRows = bandHeight - dy;
        if (overlapRows < MIN_OVERLAP_ROWS) {
            return 1.0;
        }
        // Score the lower part of the overlap only: that is the region whose newly revealed
        // rows we are going to append, and it is not affected by collapsing/parallax headers
        // at the top of the viewport.
        int firstRow = overlapRows / 2;
        int step = Math.max(1, (overlapRows - firstRow) / SCORE_ROWS);
        int total = 0;
        int bad = 0;
        for (int row = firstRow; row < overlapRows; row += step) {
            if (!moved[row]) {
                // Fixed header / status bar remnant: identical in both frames, carries no
                // information about the scroll offset.
                continue;
            }
            total++;
            if (!rowMatches(prev, row + dy, cur, row)) {
                bad++;
            }
        }
        if (total < MIN_ANCHORS) {
            return 1.0;
        }
        return (double) bad / total;
    }

    /**
     * Compares two band-relative row indices ({@code 0} is the first row of the scrollable
     * band).
     */
    public static boolean rowMatches(FrameSignature a, int rowA, FrameSignature b, int rowB) {
        int cols = FrameSignature.PROFILE_COLS;
        int indexA = rowA * cols;
        int indexB = rowB * cols;
        if (rowA < 0 || rowB < 0 || indexA + cols > a.profile.length
                || indexB + cols > b.profile.length) {
            return false;
        }
        for (int i = 0; i < cols; i++) {
            if (!near(a.profile[indexA + i], b.profile[indexB + i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean near(int first, int second) {
        for (int shift = 10; shift >= 0; shift -= 5) {
            int delta = ((first >> shift) & 0x1F) - ((second >> shift) & 0x1F);
            if (delta > 1 || delta < -1) {
                return false;
            }
        }
        return true;
    }
}
