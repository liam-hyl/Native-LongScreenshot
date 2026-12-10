# Native-LongScreenshot v3.0.1

Bug fix for the color of light surfaces, plus a one-line device probe in the log.

## Fixed: green cast on near-white areas

Long screenshots of large light surfaces (for example the Settings app) looked slightly green,
while normal screenshots looked correct. The composite buffer used `RGB_565`, which stores
red/blue with 5 bits and green with 6. Some light grays quantize to a green-biased triple, e.g.
`#F1F1F1` becomes `(239,243,239)` — a difference that is visible on a large flat background.

The composite buffer now follows the captured frames:

- `ARGB_8888` frames are composited as `ARGB_8888`;
- `RGB_565` only for frames that are natively `RGB_565`, or when the `ARGB_8888` allocation fails.

The memory budget was recalculated for 4 bytes per pixel, so the maximum stitched height is
unchanged (GPU limit minus 512 px).

## Added: device profile in the log

The first captured frame now produces one line with everything that differs between devices:

```
I LongSS: device: Xiaomi POCO F6 (peridot) sdk=37 gpuMaxTexture=16384 maxStitchedHeight=15872 api=android.window.ScreenCaptureInternal frame=ARGB_8888 cs=Display P3
I LongSS: composite buffer 1220x15872 ARGB_8888 (frames ARGB_8888)
```

`GL_MAX_TEXTURE_SIZE` is probed once per `:screenshot` process (EGL pbuffer, cached); the frame
config, color space and capture API are recorded from the first frame. Color or height reports from
other devices can be diagnosed from that line alone.

## Upgrading

Same signature and application id, so install over 3.0.0. Restart SystemUI or reboot afterwards so
LSPosed injects the new code:

```bash
killall com.android.systemui
```

## Unchanged

- Requirements: LineageOS 22–24 (24 verified), LSPosed (legacy Xposed API 82), KernelSU or Magisk.
- Enable **Click to partial screenshot** in Settings → System → Buttons.
- Volume key stops the capture; there is no notification.

**License:** GPL-3.0-only.
