// SPDX-License-Identifier: GPL-3.0-only

package win.liamhui.longscreenshot;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserHandle;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Orchestrates one long-screenshot session.
 *
 * <p>Flow (mirrors the original project's {@code ScrollCaptureOrchestratorImpl}, adapted to run
 * inside SystemUI):</p>
 * <ol>
 *   <li>send the native preview to the back so the captured app is visible again (the preview
 *       activity is <b>not</b> finished — it is reused at the end, which avoids SystemUI's
 *       "no long screenshot available" path and any relaunch flicker);</li>
 *   <li>capture the current viewport (frame 0 — the very screenshot the user just took);</li>
 *   <li>inject swipe-up gestures, capture, detect the offset, append the new rows, repeat
 *       until the content stops moving, the user presses a volume key, or a safety limit is
 *       hit;</li>
 *   <li>bring the preview back and swap its image for the stitched long image.</li>
 * </ol>
 */
final class CaptureController implements Runnable {

    private final Context appContext;
    private final Object bitmapScreenshot;
    private final Object holder;
    private final UserHandle userHandle;
    private final int displayId;
    private final int width;
    private final int height;
    private final int bandTop;
    private final int bandBottom;
    private CaptureConfig config;
    private final CaptureControl control;

    private Activity activity;
    private int taskId = -1;
    private boolean backgrounded;

    private final ScreenCaptureApi captureApi = new ScreenCaptureApi();
    private final GestureInjector gestures = new GestureInjector();
    private final FrameReader reader;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean finished = new AtomicBoolean(false);

    private CaptureController(Context appContext, Activity activity, Object bitmapScreenshot,
                              Object holder, UserHandle userHandle,
                              int displayId, int width, int height, int bandTop, int bandBottom) {
        this.appContext = appContext;
        this.activity = activity;
        this.bitmapScreenshot = bitmapScreenshot;
        this.holder = holder;
        this.userHandle = userHandle;
        this.displayId = displayId;
        this.width = width;
        this.height = height;
        this.bandTop = bandTop;
        this.bandBottom = bandBottom;
        this.reader = new FrameReader(width, height, bandTop, bandBottom);
        this.control = new CaptureControl(appContext);
    }

    static void start(Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            if (!StopChannel.isHookActive(activity.getApplicationContext())) {
                ModuleLog.e("system_server hook is not active: enable the System Framework scope"
                        + " (package android) and reboot");
                Ui.toast(activity, "长截屏需要「系统框架」作用域：请在 LSPosed 中勾选「系统框架」并重启");
                PreviewInjector.setButtonEnabled(activity, true);
                return;
            }
            Object bitmapScreenshot = SystemUiFacade.longScreenshot(activity);
            Object holder = SystemUiFacade.holder(activity);
            if (bitmapScreenshot == null || holder == null) {
                ModuleLog.e("cannot start: longScreenshot=" + bitmapScreenshot + ", holder=" + holder);
                Ui.toast(activity, "长截屏：当前界面不支持（缺少预览数据）");
                PreviewInjector.setButtonEnabled(activity, true);
                return;
            }
            int[] insets = SystemUiFacade.systemBarInsets(activity);
            int[] size = SystemUiFacade.realSize(activity);
            int width = size[0];
            int height = size[1];
            int bandTop = Math.max(0, insets[0]);
            int bandBottom = height - Math.max(0, insets[1]);
            if (bandBottom - bandTop < height / 2) {
                bandTop = 0;
                bandBottom = height;
            }
            // Stitch from the upper half of the viewport only: app bottom bars / tab bars stay
            // below this line and are therefore captured exactly once, at the very end.
            int safeBottom = CaptureConfig.safeBandBottom(bandTop, height);
            bandBottom = Math.min(bandBottom, safeBottom);
            CaptureController controller = new CaptureController(
                    activity.getApplicationContext(),
                    activity,
                    bitmapScreenshot,
                    holder,
                    SystemUiFacade.userHandle(activity),
                    SystemUiFacade.displayId(activity),
                    width, height, bandTop, bandBottom);
            ModuleLog.i("session start: display=" + width + "x" + height
                    + " band=[" + bandTop + "," + bandBottom + ")");
            controller.begin(activity);
        } catch (Throwable throwable) {
            ModuleLog.e("start failed", throwable);
            Ui.toast(activity, "长截屏启动失败");
            PreviewInjector.setButtonEnabled(activity, true);
        }
    }

    private void begin(Activity activity) {
        try {
            taskId = activity.getTaskId();
        } catch (Throwable throwable) {
            ModuleLog.w("getTaskId failed: " + throwable);
        }
        try {
            backgrounded = activity.moveTaskToBack(true);
        } catch (Throwable throwable) {
            ModuleLog.w("moveTaskToBack failed: " + throwable);
        }
        if (!backgrounded) {
            // Cannot keep the preview around: dismiss it. The result is then saved straight to
            // the gallery (there is no relaunch path any more).
            try {
                activity.finishAndRemoveTask();
            } catch (Throwable throwable) {
                try {
                    activity.finish();
                } catch (Throwable ignored) {
                    // nothing else we can do
                }
            }
        }
        ModuleLog.i("preview backgrounded=" + backgrounded + " task=" + taskId);
        Thread thread = new Thread(this, "LongSS-capture");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void run() {
        long startedAt = SystemClock.uptimeMillis();
        Bitmap result = null;
        FrameStitcher stitcher = null;
        boolean success = false;
        try {
            // Give the preview window time to disappear so it is not part of frame 0.
            GestureInjector.sleep(500);
            if (!captureApi.init()) {
                throw new IllegalStateException("截屏接口不可用: " + captureApi.failureReason());
            }
            if (!gestures.init()) {
                throw new IllegalStateException("手势注入不可用: " + gestures.failureReason());
            }
            // Probe GL_MAX_TEXTURE_SIZE here, on the capture thread: creating an EGL context in
            // the click handler would run on the UI thread. GpuLimits caches the result per
            // process, so this normally happens once per :screenshot process lifetime.
            config = CaptureConfig.create(width, height, GpuLimits.maxExportHeight());
            // Printed on every session so the effective limit can always be verified, even when
            // the one-time probe log scrolled away long ago.
            ModuleLog.i("capture config: maxHeight=" + config.maxCompositeHeight
                    + " gpuMaxTexture=" + GpuLimits.maxTextureSize()
                    + " swipe=" + config.swipeDistance + " settle=" + config.settleMs);
            control.start();
            if (config.scrollToTopFirst) {
                scrollToTop(startedAt);
            }

            // Wait until the app underneath is fully visible again (the preview window was just
            // dismissed) so frame 0 is not a half-faded transition.
            Bitmap first = awaitStableFrame(2500);
            if (first == null) {
                throw new IllegalStateException("首帧截图失败");
            }
            if (Bitmaps.looksBlank(first)) {
                first.recycle();
                throw new IllegalStateException("画面为空（可能是安全界面）");
            }
            Bitmap.Config frameConfig = first.getConfig();
            ModuleLog.i("frame config=" + frameConfig + " colorSpace=" + colorSpaceName(first));
            stitcher = new FrameStitcher(width, height, bandTop, bandBottom, config, frameConfig);
            stitcher.start(first);

            int frames = 0;
            int stableRounds = 0;
            int overshootRounds = 0;
            int captureFailures = 0;
            int observedMovedRows = 0;
            int stepPx = config.swipeDistance;
            int fromY = config.swipeFromY(height);
            int minToY = (int) (height * 0.10f);
            while (frames < config.maxFrames
                    && SystemClock.uptimeMillis() - startedAt < config.sessionBudgetMs) {
                if (control.isStopRequested()) {
                    ModuleLog.i("stopped by user after " + frames + " frame(s)");
                    break;
                }
                if (stitcher.remaining() <= config.minNewContent) {
                    ModuleLog.w("height limit reached, stopping");
                    break;
                }
                int toY = Math.max(minToY, fromY - stepPx);
                if (!gestures.swipe(width, fromY, toY, config.swipeDurationMs)) {
                    ModuleLog.w("swipe rejected, stopping");
                    break;
                }
                GestureInjector.sleep(config.settleMs);
                Bitmap next = captureSoftware();
                if (control.isStopRequested()) {
                    if (next != null) {
                        next.recycle();
                    }
                    ModuleLog.i("stopped by user after " + frames + " frame(s)");
                    break;
                }
                if (next == null) {
                    captureFailures++;
                    ModuleLog.w("capture returned null (" + captureFailures + ")");
                    if (captureFailures >= 3) {
                        throw new IllegalStateException("截图失败（连续 3 次）");
                    }
                    GestureInjector.sleep(200);
                    continue;
                }
                int offset = stitcher.step(next);
                observedMovedRows += stitcher.lastMovedRows();
                ModuleLog.i("frame " + frames + " offset=" + offset
                        + " movedRows=" + stitcher.lastMovedRows()
                        + " stepPx=" + stepPx
                        + " appendedRows=" + stitcher.appendedRows());
                if (offset == FrameStitcher.STEP_TOO_FAR) {
                    // The page jumped further than the two frames can overlap. Shrink the
                    // gesture and continue from the new position instead of giving up.
                    overshootRounds++;
                    stepPx = Math.max(360, stepPx * 6 / 10);
                    stitcher.setExpectedStep(stepPx);
                    ModuleLog.w("scroll overshoot, next step " + stepPx + "px");
                    if (overshootRounds >= 2) {
                        if (stitcher.started()) {
                            break;
                        }
                        throw new IllegalStateException("滚动幅度过大，无法拼接（请重试）");
                    }
                    continue;
                }
                if (offset < config.minNewContent) {
                    stableRounds++;
                    if (stableRounds >= config.stableRounds) {
                        ModuleLog.i("bottom reached after " + frames + " frame(s)");
                        break;
                    }
                } else {
                    stableRounds = 0;
                    overshootRounds = 0;
                }
                frames++;
            }

            if (!stitcher.started()) {
                ModuleLog.e("no stitch: movedRowsTotal=" + observedMovedRows
                        + " frames=" + frames + " overshoot=" + overshootRounds
                        + " captureFailures=" + captureFailures);
                throw new IllegalStateException(control.isStopRequested()
                        ? "已停止（还没截到内容）"
                        : (stitcher.everMoved()
                                ? "滚动幅度过大，无法拼接（请重试）"
                                : "当前页面不支持长截屏（无法滚动）"));
            }
            result = stitcher.finish();
            if (result == null) {
                throw new IllegalStateException("拼接失败（没有可用帧）");
            }
            if (result.getHeight() < height / 2) {
                throw new IllegalStateException("拼接结果异常（高度 " + result.getHeight() + "）");
            }
            final Bitmap stitched = result;
            result = null;
            success = true;
            finished.set(true);
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    NativePreview.show(CaptureController.this, stitched);
                }
            });
        } catch (Throwable throwable) {
            ModuleLog.e("capture session failed", throwable);
            if (finished.compareAndSet(false, true)) {
                final Throwable error = throwable;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        NativePreview.restore(CaptureController.this, error);
                    }
                });
            }
        } finally {
            control.stop();
            if (!success && stitcher != null) {
                stitcher.release();
            }
            if (result != null && !result.isRecycled()) {
                result.recycle();
            }
        }
    }

    private void scrollToTop(long startedAt) {
        FrameSignature previous = currentSignature();
        if (previous == null) {
            return;
        }
        int from = config.swipeToY(height);
        int to = config.swipeFromY(height);
        for (int round = 0; round < config.scrollToTopRounds; round++) {
            if (SystemClock.uptimeMillis() - startedAt > config.sessionBudgetMs / 3) {
                return;
            }
            gestures.swipe(width, from, to, config.swipeDurationMs);
            GestureInjector.sleep(config.settleMs);
            FrameSignature current = currentSignature();
            if (current == null) {
                return;
            }
            if (RowMatcher.sameContent(previous, current)) {
                ModuleLog.i("already at top after " + round + " swipe(s)");
                return;
            }
            previous = current;
        }
    }

    /**
     * Captures until two consecutive frames are identical (or the timeout expires) and returns
     * the stable frame.
     */
    private Bitmap awaitStableFrame(long timeoutMs) {
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        Bitmap previousBitmap = null;
        FrameSignature previousSignature = null;
        while (SystemClock.uptimeMillis() < deadline) {
            Bitmap current = captureSoftware();
            if (current == null) {
                GestureInjector.sleep(150);
                continue;
            }
            FrameSignature signature = reader.read(current);
            if (signature == null) {
                current.recycle();
                GestureInjector.sleep(150);
                continue;
            }
            if (previousSignature != null && RowMatcher.sameContent(previousSignature, signature)) {
                if (previousBitmap != null) {
                    previousBitmap.recycle();
                }
                return current;
            }
            if (previousBitmap != null) {
                previousBitmap.recycle();
            }
            previousBitmap = current;
            previousSignature = signature;
            GestureInjector.sleep(180);
        }
        return previousBitmap;
    }

    private FrameSignature currentSignature() {
        Bitmap bitmap = captureSoftware();
        if (bitmap == null) {
            return null;
        }
        try {
            return reader.read(bitmap);
        } finally {
            bitmap.recycle();
        }
    }

    private static String colorSpaceName(Bitmap bitmap) {
        try {
            android.graphics.ColorSpace space = bitmap.getColorSpace();
            return space != null ? space.getName() : "null";
        } catch (Throwable throwable) {
            return "?";
        }
    }

    private Bitmap captureSoftware() {
        Bitmap raw = captureApi.capture(displayId);
        if (raw == null) {
            return null;
        }
        Bitmap software = Bitmaps.toSoftware(raw);
        if (software != raw) {
            raw.recycle();
        }
        return software;
    }

    // --- state used by NativePreview ---

    Context appContext() {
        return appContext;
    }

    Activity activity() {
        return activity;
    }

    int taskId() {
        return taskId;
    }

    boolean wasBackgrounded() {
        return backgrounded;
    }

    Object bitmapScreenshot() {
        return bitmapScreenshot;
    }

    Object holder() {
        return holder;
    }

    UserHandle userHandle() {
        return userHandle;
    }

    void clearActivity() {
        activity = null;
    }
}
