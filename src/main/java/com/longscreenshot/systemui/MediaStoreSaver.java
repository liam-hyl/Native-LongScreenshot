// SPDX-License-Identifier: GPL-3.0-only

package com.longscreenshot.systemui;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.OutputStream;

/**
 * Last-resort save path, used when the native preview cannot be re-opened.
 *
 * <p>SystemUI holds {@code WRITE_MEDIA_STORAGE}/{@code MANAGE_EXTERNAL_STORAGE}, so inserting
 * into {@code Pictures/Screenshots} through MediaStore works and the gallery picks the file up
 * immediately.</p>
 */
final class MediaStoreSaver {

    private MediaStoreSaver() {
    }

    static void saveInBackground(Context context, Bitmap bitmap) {
        if (context == null || bitmap == null) {
            return;
        }
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                save(context, bitmap);
            }
        }, "LongSS-save");
        thread.setDaemon(true);
        thread.start();
    }

    private static void save(Context context, Bitmap bitmap) {
        Uri uri = null;
        try {
            String name = "Screenshot_" + System.currentTimeMillis() + "_long.png";
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/Screenshots");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            uri = context.getContentResolver()
                    .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IllegalStateException("MediaStore insert returned null");
            }
            try (OutputStream stream = context.getContentResolver().openOutputStream(uri)) {
                if (stream == null) {
                    throw new IllegalStateException("no output stream");
                }
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
                stream.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            context.getContentResolver().update(uri, done, null, null);
            ModuleLog.i("fallback save ok: " + name);
        } catch (Throwable throwable) {
            ModuleLog.e("fallback save failed", throwable);
            if (uri != null) {
                try {
                    context.getContentResolver().delete(uri, null, null);
                } catch (Throwable ignored) {
                    // best effort
                }
            }
        }
    }
}
