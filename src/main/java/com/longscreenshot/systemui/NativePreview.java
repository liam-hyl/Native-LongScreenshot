// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Hands the stitched image back to the native preview.
 *
 * <p>The preview activity was only sent to the back, so the preferred path is to bring its task
 * forward again and swap {@code mPreview}'s drawable in place. That keeps the native
 * save/share/edit/crop behaviour and re-enables our button.</p>
 *
 * <p>If the task cannot be brought back (or the activity was reclaimed), the image is written
 * straight to the gallery instead of starting a second preview activity: the relaunch path makes
 * SystemUI finish the activity again ("no long screenshot available") and, on this build, the
 * {@code :screenshot} process dies right after it, so the user would lose the screenshot
 * entirely.</p>
 */
final class NativePreview {

    private NativePreview() {
    }

    static void show(CaptureController session, Bitmap stitched) {
        Context context = session.appContext();
        collapsePanels(context);
        ModuleLog.i("showing preview " + stitched.getWidth() + "x" + stitched.getHeight());
        // Make the wrapper ready first: if the reorder below creates a fresh instance, that
        // instance can render the long image from the shared holder.
        boolean prepared = prepareWrapper(session, stitched, context);

        Activity activity = session.activity();
        if (session.wasBackgrounded() && isUsable(activity)) {
            boolean brought = Tasks.moveTaskToFront(session.taskId());
            if (!brought) {
                brought = bringBackByReorder(session);
            }
            if (brought && applyToPreview(activity, stitched)) {
                PreviewInjector.setButtonEnabled(activity, true);
                Ui.toast(context, "长截图完成 " + stitched.getWidth() + "×" + stitched.getHeight());
                ModuleLog.i("preview brought back in place");
                verifyPreviewVisible(activity, context, stitched);
                session.clearActivity();
                return;
            }
            ModuleLog.w("in-place preview failed; saving to gallery instead");
        }
        if (prepared) {
            ModuleLog.w("saving long screenshot directly (preview not reused)");
        }
        MediaStoreSaver.saveInBackground(context, stitched);
        Ui.toast(context, "长截图已保存到相册");
        session.clearActivity();
    }

    /** Puts the original (unmodified) preview back when the capture failed. */
    static void restore(CaptureController session, Throwable error) {
        Context context = session.appContext();
        collapsePanels(context);
        Activity activity = session.activity();
        if (session.wasBackgrounded() && isUsable(activity)) {
            if (!Tasks.moveTaskToFront(session.taskId())) {
                bringBackByReorder(session);
            }
            PreviewInjector.setButtonEnabled(activity, true);
        }
        Ui.toast(context, "长截屏失败：" + describe(error));
        session.clearActivity();
    }

    /**
     * Safety net: if the preview task did not actually come to the front (some builds answer the
     * task-front call but ignore it), store the image so the screenshot is never lost.
     */
    private static void verifyPreviewVisible(final Activity activity, final Context context,
                                             final Bitmap stitched) {
        Ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    boolean visible = !activity.isDestroyed()
                            && activity.hasWindowFocus()
                            && activity.getWindow().getDecorView().isShown();
                    if (!visible) {
                        ModuleLog.w("preview not resumed; saving to gallery as a safety net");
                        MediaStoreSaver.saveInBackground(context, stitched);
                        Ui.toast(context, "预览未能回到前台，长截图已保存到相册");
                    }
                } catch (Throwable throwable) {
                    ModuleLog.w("verifyPreviewVisible failed: " + throwable);
                }
            }
        }, 1500);
    }

    private static boolean isUsable(Activity activity) {
        return activity != null && !activity.isDestroyed() && !activity.isFinishing();
    }

    private static boolean prepareWrapper(CaptureController session, Bitmap stitched, Context context) {
        try {
            BitmapDrawable drawable = new BitmapDrawable(context.getResources(), stitched);
            drawable.setBounds(0, 0, stitched.getWidth(), stitched.getHeight());
            Object screenshot = session.bitmapScreenshot();
            boolean replaced = Reflect.set(screenshot, "mBitmap", stitched)
                    && Reflect.set(screenshot, "mBitmapDrawable", drawable);
            if (!replaced) {
                return false;
            }
            return putBackIntoHolder(session, screenshot);
        } catch (Throwable throwable) {
            ModuleLog.e("prepareWrapper failed", throwable);
            return false;
        }
    }

    /** Public-API fallback: reorder the running preview instance back to the front. */
    private static boolean bringBackByReorder(CaptureController session) {
        Activity activity = session.activity();
        if (activity == null) {
            return false;
        }
        try {
            Intent intent = activity.getIntent() != null ? new Intent(activity.getIntent()) : new Intent();
            intent.setClassName(SystemUiFacade.SYSTEMUI_PACKAGE, SystemUiFacade.ACTIVITY_CLASS);
            intent.removeFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    | Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            session.appContext().startActivity(intent);
            ModuleLog.i("bringBackByReorder requested");
            return true;
        } catch (Throwable throwable) {
            ModuleLog.w("bringBackByReorder failed: " + throwable);
            return false;
        }
    }

    /** Swaps the preview content of the still-alive activity. */
    private static boolean applyToPreview(Activity activity, Bitmap stitched) {
        try {
            ImageView preview = (ImageView) Reflect.get(activity, "mPreview");
            if (preview == null) {
                ModuleLog.w("mPreview field missing");
                return false;
            }
            BitmapDrawable drawable = new BitmapDrawable(activity.getResources(), stitched);
            drawable.setBounds(0, 0, stitched.getWidth(), stitched.getHeight());
            preview.setImageDrawable(drawable);
            preview.setAlpha(1.0f);

            Object magnifier = Reflect.get(activity, "mMagnifierView");
            if (magnifier != null) {
                Reflect.set(magnifier, "mDrawable", drawable);
                invokeNoArgs(magnifier, "invalidate");
            }
            Object cropView = Reflect.get(activity, "mCropView");
            if (cropView instanceof View) {
                ((View) cropView).setVisibility(View.VISIBLE);
            }
            Object wrapper = Reflect.get(activity, "mLongScreenshot");
            if (wrapper != null) {
                boolean replaced = Reflect.set(wrapper, "mBitmap", stitched)
                        && Reflect.set(wrapper, "mBitmapDrawable", drawable);
                if (!replaced) {
                    ModuleLog.w("preview wrapper is not a BitmapScreenshot; crop math may differ");
                }
            }
            invokeNoArgs(activity, "updateImageDimensions");
            return true;
        } catch (Throwable throwable) {
            ModuleLog.e("applyToPreview failed", throwable);
            return false;
        }
    }

    private static boolean putBackIntoHolder(CaptureController session, Object screenshot) {
        Object holder = session.holder();
        if (holder == null) {
            return false;
        }
        Object reference = Reflect.get(holder, "mLongScreenshot");
        if (!(reference instanceof AtomicReference)) {
            return false;
        }
        try {
            @SuppressWarnings("unchecked")
            AtomicReference<Object> atomic = (AtomicReference<Object>) reference;
            atomic.set(screenshot);
            return true;
        } catch (Throwable throwable) {
            ModuleLog.e("holder.set failed", throwable);
            return false;
        }
    }

    private static void invokeNoArgs(Object target, String methodName) {
        if (target == null) {
            return;
        }
        try {
            Method method = Reflect.method(target.getClass(), methodName);
            if (method != null) {
                method.invoke(target);
            }
        } catch (Throwable throwable) {
            ModuleLog.w(methodName + " failed: " + throwable);
        }
    }

    /** Closes the notification shade if the user pulled it down to press "停止". */
    private static void collapsePanels(Context context) {
        try {
            Object statusBarManager = context.getSystemService(Context.STATUS_BAR_SERVICE);
            if (statusBarManager == null) {
                return;
            }
            Method method = statusBarManager.getClass().getMethod("collapsePanels");
            method.setAccessible(true);
            method.invoke(statusBarManager);
        } catch (Throwable throwable) {
            ModuleLog.w("collapsePanels failed: " + throwable);
        }
    }

    private static String describe(Throwable error) {
        if (error == null) {
            return "未知错误";
        }
        String message = error.getMessage();
        if (message == null || message.isEmpty()) {
            message = error.getClass().getSimpleName();
        }
        return message.length() > 80 ? message.substring(0, 80) : message;
    }
}
