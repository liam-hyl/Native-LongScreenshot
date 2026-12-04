# LongScreenshot SystemUI v1.0.8

LineageOS screenshot preview gets a native-looking **Long screenshot** button: it auto-scrolls,
captures and stitches the page, then returns the long image to the same native preview where
crop / save / share / edit keep working. No root shell, no Shizuku, no accessibility service and no
MediaProjection — the module runs inside SystemUI, which already holds the required permissions.

## Highlights

- Adds the long-screenshot button next to "Edit" in `LongScreenshotActivity` (same 56 dp FAB style).
- In-place preview reuse: the preview is backgrounded for the capture and brought back with the
  stitched image swapped in; if that fails the image is saved straight to the gallery.
- Stitching uses a middle safe band, so app bottom bars / tab bars are never repeated.
- Frame matcher tolerates dynamic content (collapsing toolbars, video/GIF).
- Volume key stops the capture; with the **System Framework** scope the key is consumed entirely
  (volume unchanged, no volume panel).
- Up to 20 000 px (≈7 screens) per long image.
- 8 JVM unit tests for the offset matcher; self-contained build with no Gradle.

## Install

1. Install `LongScreenshot-SystemUI-1.0.8.apk`.
2. LSPosed Manager → Modules → **LongScreenshot (SystemUI)** → enable.
3. Scopes: **System UI** (`com.android.systemui`) **and System Framework** (`android`).
4. Reboot (or restart SystemUI).

Full instructions: [README](https://github.com/liam-hyl/LongScreenshot-SystemUI#readme) ·
History: [CHANGELOG](https://github.com/liam-hyl/LongScreenshot-SystemUI/blob/main/CHANGELOG.md)

## Requirements

LineageOS 24.0 (Android 17), LSPosed (legacy Xposed API 82), KernelSU or Magisk.

**License:** GPL-3.0-only.
