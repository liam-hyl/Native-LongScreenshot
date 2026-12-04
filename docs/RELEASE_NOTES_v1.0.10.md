# LongScreenshot SystemUI v1.0.10

The long-image height limit is now **measured on the device** instead of assumed.

## Why

SystemUI exports the preview through `HardwareRenderer.createHardwareBitmap(renderNode, w, h)`, so
the cropped image must fit into one GPU layer. Above the GPU's `GL_MAX_TEXTURE_SIZE` the hardware
bitmap cannot be created and the saved PNG is completely black, while the on-screen preview — which
is only scaled — still looks correct.

## What changed

- `GpuLimits` creates a throw-away 1×1 EGL pbuffer context at the start of a capture and reads
  `GL_MAX_TEXTURE_SIZE` from the driver; the stitched height is capped at that value minus 512 px
  (and by the heap budget). The result is logged:

  ```
  I LongSS: GPU GL_MAX_TEXTURE_SIZE=16384 -> max stitched height=15872
  ```

- If the probe fails (headless/no EGL), the module falls back to 16 000 px.
- Everything else is unchanged from 1.0.9.

## Install

1. Install `LongScreenshot-SystemUI-1.0.10.apk`.
2. LSPosed Manager → Modules → **LongScreenshot (SystemUI)** → enable.
3. Scopes: **System UI** (`com.android.systemui`) **and System Framework** (`android`).
4. Reboot (or restart SystemUI).

Full instructions: [README](https://github.com/liam-hyl/LongScreenshot-SystemUI#readme) ·
History: [CHANGELOG](https://github.com/liam-hyl/LongScreenshot-SystemUI/blob/main/CHANGELOG.md)

**License:** GPL-3.0-only.
