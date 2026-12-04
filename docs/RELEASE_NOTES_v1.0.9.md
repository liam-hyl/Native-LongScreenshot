# LongScreenshot SystemUI v1.0.9

Fixes **black saved images** for very long screenshots.

## What was wrong

SystemUI exports the preview through `HardwareRenderer.createHardwareBitmap(renderNode, w, h)`.
The Android GPU layer limit on this device is 16384 px, so a stitched image taller than that could
not be rendered into a hardware bitmap: the PNG came out completely black even though the preview
looked fine (the preview is only scaled on screen, it does not go through a full-size layer).

## What changed

- Maximum stitched height is now **16 000 px** (safely below the GPU layer limit), with the reason
  documented in `CaptureConfig.create`.
- Everything else is unchanged from 1.0.8.

## Install

1. Install `LongScreenshot-SystemUI-1.0.9.apk`.
2. LSPosed Manager → Modules → **LongScreenshot (SystemUI)** → enable.
3. Scopes: **System UI** (`com.android.systemui`) **and System Framework** (`android`).
4. Reboot (or restart SystemUI).

Full instructions: [README](https://github.com/liam-hyl/LongScreenshot-SystemUI#readme) ·
History: [CHANGELOG](https://github.com/liam-hyl/LongScreenshot-SystemUI/blob/main/CHANGELOG.md)

**License:** GPL-3.0-only.
