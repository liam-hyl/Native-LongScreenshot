# LongScreenshot SystemUI v1.0.12

Logging only — makes the GPU probe verifiable at a glance.

## What changed

- Probe result is now explicit:

  ```
  I LongSS: GPU probe ok: GL_MAX_TEXTURE_SIZE=16384 -> max stitched height=15872
  ```

  or, when it fails:

  ```
  W LongSS: GPU probe failed (reason above), falling back to GL_MAX_TEXTURE_SIZE=16000
  ```

- Every capture also prints its effective settings, so you do not have to find the one-time probe
  line (the probe runs once per `:screenshot` process and is cached):

  ```
  I LongSS: capture config: maxHeight=15872 gpuMaxTexture=16384 swipe=922 settle=600
  ```

- No behaviour change.

## Install

1. Install `LongScreenshot-SystemUI-1.0.12.apk`.
2. LSPosed Manager → Modules → **LongScreenshot (SystemUI)** → enable.
3. Scopes: **System UI** (`com.android.systemui`) **and System Framework** (`android`).
4. Reboot (or restart SystemUI).

Full instructions: [README](https://github.com/liam-hyl/LongScreenshot-SystemUI#readme) ·
History: [CHANGELOG](https://github.com/liam-hyl/LongScreenshot-SystemUI/blob/main/CHANGELOG.md)

**License:** GPL-3.0-only.
