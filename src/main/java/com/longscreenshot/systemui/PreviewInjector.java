// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

/**
 * Adds the "长截屏" action next to the native pencil ("编辑") button of the screenshot preview.
 *
 * <p>The preview layout ({@code res/layout/long_screenshot.xml}) is a
 * {@code androidx.constraintlayout.widget.ConstraintLayout} with a 56dp {@code ImageButton}
 * whose id is {@code edit}, constrained to the bottom/end corner with 16dp margins. We clone
 * that button's background, tint and padding, and constrain the new button to the left of it,
 * so both buttons look identical without loading any extra resources.</p>
 */
final class PreviewInjector {

    private static final String TAG_TAG = "LongSS.button";
    private static final int GAP_DP = 12;
    private static final int FALLBACK_ICON_DP = 24;

    private PreviewInjector() {
    }

    static void inject(Activity activity) {
        if (activity == null) {
            return;
        }
        View edit = findEditButton(activity);
        if (edit == null) {
            ModuleLog.w("native edit button not found; long-screenshot button not injected");
            return;
        }
        ViewGroup parent = edit.getParent() instanceof ViewGroup ? (ViewGroup) edit.getParent() : null;
        if (parent == null) {
            ModuleLog.w("edit button has no parent; skip injection");
            return;
        }
        if (parent.findViewWithTag(TAG_TAG) != null) {
            ModuleLog.d("long-screenshot button already injected");
            return;
        }
        View button = createButton(activity, edit);
        if (button == null) {
            return;
        }
        ViewGroup.MarginLayoutParams params = createLayoutParams(parent, edit);
        if (params == null) {
            ModuleLog.w("could not create constraint layout params (parent=" + parent.getClass().getName() + ")");
            return;
        }
        try {
            parent.addView(button, params);
            ModuleLog.i("long-screenshot button injected (parent=" + parent.getClass().getName()
                    + ", editId=" + edit.getId() + ")");
        } catch (Throwable throwable) {
            ModuleLog.e("addView failed", throwable);
        }
    }

    /** Re-enables the injected button after a capture session finished. */
    static void setButtonEnabled(Activity activity, boolean enabled) {
        try {
            View edit = findEditButton(activity);
            if (edit == null) {
                return;
            }
            ViewGroup parent = edit.getParent() instanceof ViewGroup ? (ViewGroup) edit.getParent() : null;
            if (parent == null) {
                return;
            }
            View button = parent.findViewWithTag(TAG_TAG);
            if (button != null) {
                button.setEnabled(enabled);
            }
        } catch (Throwable throwable) {
            ModuleLog.w("setButtonEnabled failed: " + throwable);
        }
    }

    private static View findEditButton(Activity activity) {
        int id = SystemUiFacade.id(activity, "edit");
        View view = id > 0 ? activity.findViewById(id) : null;
        if (view != null) {
            return view;
        }
        // Fallback: the known id from the analysed build.
        return activity.findViewById(0x7f0a0304);
    }

    private static View createButton(Activity activity, View edit) {
        try {
            ImageButton button = new ImageButton(activity);
            button.setId(View.generateViewId());
            button.setTag(TAG_TAG);
            button.setContentDescription("长截屏");
            button.setTooltipText("长截屏");
            button.setClickable(true);
            button.setFocusable(true);
            button.setScaleType(ImageView.ScaleType.FIT_CENTER);
            button.setBackground(copyBackground(activity, edit));
            button.setElevation(edit.getElevation());

            if (edit instanceof ImageView) {
                ImageView image = (ImageView) edit;
                button.setPaddingRelative(image.getPaddingStart(), image.getPaddingTop(),
                        image.getPaddingEnd(), image.getPaddingBottom());
                button.setImageTintList(image.getImageTintList());
            }

            Drawable icon = loadScrollIcon(activity);
            if (icon != null) {
                button.setImageDrawable(icon);
            }

            button.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(final View view) {
                    view.setEnabled(false);
                    ModuleLog.i("long-screenshot button clicked");
                    CaptureController.start(activity);
                }
            });
            return button;
        } catch (Throwable throwable) {
            ModuleLog.e("createButton failed", throwable);
            return null;
        }
    }

    private static Drawable copyBackground(Activity activity, View edit) {
        Drawable background = edit.getBackground();
        if (background == null) {
            return null;
        }
        try {
            Drawable.ConstantState state = background.getConstantState();
            if (state != null) {
                return state.newDrawable(activity.getResources(), activity.getTheme()).mutate();
            }
        } catch (Throwable throwable) {
            ModuleLog.w("copy background failed: " + throwable);
        }
        return background;
    }

    /** Uses SystemUI's own double-chevron drawable, or a hand drawn fallback. */
    private static Drawable loadScrollIcon(Activity activity) {
        try {
            int id = SystemUiFacade.drawableId(activity, "ic_screenshot_scroll");
            if (id > 0) {
                Drawable drawable = activity.getResources().getDrawable(id, activity.getTheme());
                if (drawable != null) {
                    Drawable.ConstantState state = drawable.getConstantState();
                    return state != null ? state.newDrawable(activity.getResources()).mutate() : drawable;
                }
            }
        } catch (Throwable throwable) {
            ModuleLog.w("load ic_screenshot_scroll failed: " + throwable);
        }
        return drawFallbackIcon(activity);
    }

    private static Drawable drawFallbackIcon(Activity activity) {
        Resources resources = activity.getResources();
        int size = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                FALLBACK_ICON_DP, resources.getDisplayMetrics()));
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(size / 10f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        Path up = new Path();
        up.moveTo(size * 0.22f, size * 0.40f);
        up.lineTo(size * 0.5f, size * 0.16f);
        up.lineTo(size * 0.78f, size * 0.40f);
        Path down = new Path();
        down.moveTo(size * 0.22f, size * 0.60f);
        down.lineTo(size * 0.5f, size * 0.84f);
        down.lineTo(size * 0.78f, size * 0.60f);
        canvas.drawPath(up, paint);
        canvas.drawPath(down, paint);
        return new BitmapDrawable(resources, bitmap);
    }

    /**
     * Reuses the parent's own LayoutParams implementation (ConstraintLayout.LayoutParams) so
     * the view is positioned relatively to the native edit button.
     */
    private static ViewGroup.MarginLayoutParams createLayoutParams(ViewGroup parent, View edit) {
        ViewGroup.LayoutParams editParams = edit.getLayoutParams();
        int width = editParams != null ? editParams.width : ViewGroup.LayoutParams.WRAP_CONTENT;
        int height = editParams != null ? editParams.height : ViewGroup.LayoutParams.WRAP_CONTENT;
        if (editParams == null) {
            return null;
        }
        Object params = null;
        try {
            Constructor<?> constructor = editParams.getClass().getConstructor(int.class, int.class);
            params = constructor.newInstance(width, height);
        } catch (Throwable throwable) {
            ModuleLog.w("clone layout params failed: " + throwable);
        }
        if (!(params instanceof ViewGroup.MarginLayoutParams)) {
            return null;
        }
        ViewGroup.MarginLayoutParams marginParams = (ViewGroup.MarginLayoutParams) params;
        marginParams.width = width;
        marginParams.height = height;
        int gap = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, GAP_DP,
                edit.getResources().getDisplayMetrics()));
        // The button is anchored with endToStart, so the gap to the native edit button is
        // controlled by the END margin (right margin in LTR).
        marginParams.setMargins(0, 0, gap, 0);
        marginParams.setMarginEnd(gap);
        marginParams.setMarginStart(0);
        setConstraint(marginParams, "endToStart", edit.getId());
        setConstraint(marginParams, "topToTop", edit.getId());
        setConstraint(marginParams, "bottomToBottom", edit.getId());
        return marginParams;
    }

    private static void setConstraint(Object params, String name, int value) {
        try {
            Field field = params.getClass().getField(name);
            field.setInt(params, value);
        } catch (Throwable throwable) {
            ModuleLog.w("constraint " + name + " unavailable: " + throwable);
        }
    }
}
