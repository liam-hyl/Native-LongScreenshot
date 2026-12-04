# LongScreenshot SystemUI v1.0.11

Small internal follow-up to v1.0.10 — no behaviour change for users.

## What changed

- The `GL_MAX_TEXTURE_SIZE` probe now runs on the capture worker thread instead of the click
  handler, so creating the throw-away EGL context never runs on the UI thread.
- The probe still runs **once per `:screenshot` process** and the value is cached in a static
  field, so only the first capture after a SystemUI (re)start logs:

  ```
  I LongSS: GPU GL_MAX_TEXTURE_SIZE=16384 -> max stitched height=15872
  ```

- Everything else is unchanged from 1.0.10.

## Install

1. Install `LongScreenshot-SystemUI-1.0.11.apk`.
2. LSPosed Manager → Modules → **LongScreenshot (SystemUI)** → enable.
3. Scopes: **System UI** (`com.android.systemui`) **and System Framework** (`android`).
4. Reboot (or restart SystemUI).

Full instructions: [README](https://github.com/liam-hyl/LongScreenshot-SystemUI#readme) ·
History: [CHANGELOG](https://github.com/liam-hyl/LongScreenshot-SystemUI/blob/main/CHANGELOG.md)

**License:** GPL-3.0-only.
