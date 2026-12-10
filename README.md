# Native-LongScreenshot

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**English** · [中文](README.zh-CN.md)

Adds a long-screenshot button to the LineageOS partial-screenshot preview. After tapping it, the module scrolls the current app, captures each screen and stitches them into one long image. The result is shown in the same preview, where it can still be cropped, saved, shared or edited.

Screenshots are saved to `Pictures/Screenshots`.

> **Click to partial screenshot** must be enabled in Settings → System → Buttons. Otherwise screenshots are saved directly and the preview does not open.

```text
screenshot → preview → Long screenshot → auto scroll, capture, stitch
                              ↓
                         long image preview → save
```

## Requirements

| Item | Requirement |
|---|---|
| ROM | Verified on LineageOS 24.0 (Android 17); other ROMs, see Compatibility below |
| Framework | LSPosed (legacy Xposed API 82) |
| Root | KernelSU or Magisk |

## Compatibility

The target ROM must satisfy both conditions:

1. It contains `com.android.systemui.screenshot.scroll.LongScreenshotActivity`. The class exists in AOSP 15 and newer.
2. It contains the partial-screenshot patch LineageOS added in 2022 ([commit `82fe7587`](https://github.com/LineageOS/android_frameworks_base/commit/82fe758736a82405bdf8b9caf893c28438101215)). The patch makes an ordinary screenshot open that activity and provides the replaceable `ScrollCaptureController$BitmapScreenshot`. AOSP does not contain it.

If condition 2 is missing, an ordinary screenshot only shows the AOSP chip and the preview activity never starts, so the module cannot inject the button.

| ROM | Status |
|---|---|
| LineageOS 24.x (Android 17) | Verified |
| LineageOS 22.x / 23.x (Android 15/16) | Not tested on hardware; same code path, capture falls back to `android.window.ScreenCapture` |
| LineageOS 21.x and older (Android 14 and below) | Not supported; the classes are in `screenshot` without the `.scroll` subpackage |
| Other ROMs with the patch | crDroid 17.0, Evolution X (cnb/bka), PixelOS (seventeen), RisingOS Revived (sixteen), DerpFest (16/17), AICP (w16.2), BlissRoms (xylobium); not tested on hardware. Run `bash tools/check-rom.sh` to check a build |
| AOSP/Pixel ROMs without the patch | Not supported, including YAAP, CalyxOS, GrapheneOS, AOSPA, LMODroid 16+ and stock Pixel. These use the AOSP chip; some have their own scroll capture |
| MIUI/HyperOS, One UI, ColorOS, etc. | Not supported; the module does not inject the button |

The module uses pure DEX and is architecture independent. The target SystemUI needs `INJECT_EVENTS`, `READ_FRAME_BUFFER` and `WRITE_SECURE_SETTINGS`; AOSP-based builds usually have them.

The compatibility checks and the ROM source survey are in [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md).

## Installation

1. Install `Native-LongScreenshot-*.*.*.apk`.
   - After installing, enable the module and select scopes again in LSPosed.
2. Open LSPosed Manager and enable **Native LongScreenshot** under Modules.
3. Select both scopes:
   - **System UI**: `com.android.systemui`
   - **System Framework**: `android`
4. Reboot, or restart SystemUI:

```bash
killall com.android.systemui
```

### Checking that the module loaded

Run:

```bash
adb logcat -s LongSS
```

After a screenshot the log should contain something like:

```text
I LongSS: load package=com.android.systemui process=com.android.systemui:screenshot sdk=37 ...
I LongSS: hook installed: com.android.systemui.screenshot.scroll.LongScreenshotActivity#onCreate
I LongSS: long-screenshot button injected (parent=androidx.constraintlayout.widget.ConstraintLayout, editId=...)
```

If there is no `LongSS` line, check that the module is enabled, the scopes are correct and SystemUI was restarted.

## Usage

1. Press Power and Volume Down to open the screenshot preview.
2. Tap the double-chevron button to the left of the edit button in the bottom-right corner.
3. The preview goes to the background and the module scrolls the current app and captures each screen. Do not touch the screen while it runs.
4. To stop early, press a volume key. The key event is consumed by `system_server`, so the volume does not change and the panel does not appear; what was captured is still stitched.
5. The preview returns with the stitched result. Drag the top/bottom edges to crop, then save, share or edit.

Save path:

```text
Pictures/Screenshots/Screenshot_<time>_<app>.png
```

## Implementation

| Step | Implementation |
|---|---|
| Button injection | Hook `LongScreenshotActivity#onCreate`; add the button as a sibling of `R.id.edit` in the `ConstraintLayout` of `long_screenshot.xml` |
| Button style | Reuse the edit button's background, tint and padding; size 56dp; icon `ic_screenshot_scroll` |
| Screen capture | `IWindowManager.captureDisplay(displayId, CaptureArgs, listener)` with `ScreenCaptureInternal` (Android 17) or `ScreenCapture` (Android 14–16) |
| Scrolling | `IInputManager.injectInputEvent(MotionEvent, 0)` with DOWN, MOVE and UP events |
| Stitching | Match overlapping rows between consecutive frames and append only new content; incremental composition in the frame's `Bitmap.Config` (`ARGB_8888`, `RGB_565` only for 565 frames or when the 8888 allocation fails). Classes: `RowMatcher`, `FrameStitcher`, `CompositeBuffer`; 9 JVM tests |
| Stitch range | Each frame appends only from the upper 55% of the usable height, which avoids repeats from bottom navigation bars, tab bars and floating buttons; the bottom region is appended once from the last frame |
| Preview update | Replace `mBitmap` / `mBitmapDrawable` in `BitmapScreenshot` and put it back into `LongScreenshotData`; fall back to replacing `mPreview`'s drawable |
| Saving | Use SystemUI's `ImageExporter` to save through MediaStore; on failure fall back to the module's own MediaStore save |

## Known limitations

- Starts capturing downward from the current position and does not return to the top. Scroll to the top first if the whole page is needed.
- Long-image height is limited by the GPU maximum texture size. SystemUI exports through `HardwareRenderer.createHardwareBitmap`; layers above the GPU texture size may render black.
  - The module probes `GL_MAX_TEXTURE_SIZE` in the `:screenshot` process and keeps 512 px of margin.
  - On probe failure the limit is 16000 px.
  - For example, on a device with a 16K maximum texture size the limit is about 15900 px, usually about 6 screens. Content beyond the limit is truncated but the image is still exported normally.
- Only vertical scrolling is supported; horizontal lists and ViewPager paging are not.
- `FLAG_SECURE` screens cannot be captured properly and usually produce a black image; on an empty frame the module restores the original preview.
- The composite is 8-bit. Frames keep their own `Bitmap.Config` (`ARGB_8888`, `RGB_565` stays 565); higher bit depths (`RGBA_F16`, `RGBA_1010102`) are not preserved, and SystemUI's export path (`HardwareRenderer.createHardwareBitmap`) is `RGBA_8888` as well, so a long image cannot carry HDR.
- Dynamic content such as video, GIF and scrolling captions can affect frame matching and stitching.
- The module depends on SystemUI internal class names and fields. A ROM update that changes them is logged and the related operation stops.

## Troubleshooting

| Problem | Check |
|---|---|
| A system framework scope is required | Enable **System Framework** (`android`) in LSPosed, then reboot. The `system_server` hook is injected only at boot |
| LSPosed does not show a recommended scope | Use 1.0.1 or newer. Older versions can select the System UI scope manually |
| No long-screenshot button in the preview | Make sure **Click to partial screenshot** is enabled; run `bash tools/check-rom.sh` to check whether the ROM has the required patch; then check `adb logcat -s LongSS` |
| No module records in the log | Check the module enable state, LSPosed scopes and whether SystemUI was restarted |
| `edit button not found` in the log | The ROM's screenshot preview layout may have changed; see [`docs/ANALYSIS.md`](docs/ANALYSIS.md) |
| Tapping the button does not scroll | Make sure the current page can scroll; `FLAG_SECURE` pages cannot be captured |
| A failure is reported after the capture | Check logs such as `task-front methods:`, `preview brought back in place` and `bestOffset/bestMismatch`. If the preview cannot be restored the module tries to save the image directly |
| Duplicate or missing rows after stitching | Dynamic pages can affect matching. Adjust `CaptureConfig.settleMs` or reduce `swipeDistance` and rebuild |
| Saving fails | Check the `LongSS` log. The module falls back to MediaStore |

Full capture trace:

```bash
adb logcat -s LongSS
```

Each frame logs one line, for example `frame N offset=... appendedRows=...`.

## Build

Before the first build, run the toolchain setup (about 800 MB download; reused afterwards):

```bash
bash tools/bootstrap.sh
```

To use an existing toolchain:

```bash
LONGS_SCREENSHOT_TOOLCHAIN=/path/to/other/.toolchain bash tools/bootstrap.sh
```

Build the APK, run the JVM tests and sign:

```bash
bash tools/build.sh
```

Output:

```text
dist/Native-LongScreenshot-3.0.1.apk
```

Build chain:

```text
aapt2 link → javac (Java 8) → d8 (min-api 30) → zipalign → apksigner
```

No Gradle or Android Studio needed. `tools/build.sh` compiles and runs `tests/RowMatcherTest.java` first and aborts if a test fails.

The platform `android.jar` used for compilation does not contain `java.lang.invoke.LambdaMetafactory`, so the sources use anonymous inner classes instead of lambdas.

## Project layout

```text
lsposed-module/
├── AndroidManifest.xml                # Xposed module metadata
├── assets/xposed_init                 # module entry point
├── res/values/arrays.xml              # LSPosed recommended scopes
├── src/main/java/win/liamhui/longscreenshot/
│   ├── ModuleEntry.java               # hooks the activity and system_server volume keys
│   ├── PreviewInjector.java           # injects the long-screenshot button
│   ├── CaptureController.java         # capture session control
│   ├── ScreenCaptureApi.java          # calls IWindowManager.captureDisplay
│   ├── GestureInjector.java           # calls IInputManager.injectInputEvent
│   ├── FrameSignature / RowMatcher    # row signatures and offset matching
│   ├── FrameStitcher / CompositeBuffer # stitching and memory management
│   ├── NativePreview.java             # updates the native preview, falls back to gallery save
│   ├── MediaStoreSaver.java           # MediaStore save
│   ├── CaptureControl.java            # stop broadcast and capture window
│   ├── StopChannel.java               # capture window handshake and hook state
│   ├── GpuLimits.java                 # probes the GPU texture size limit
│   ├── Tasks.java                     # brings the preview task back to the front
│   ├── SystemUiFacade.java            # activity, insets and intent reflection
│   └── Reflect.java / ModuleLog.java / Ui.java / CaptureConfig.java / Bitmaps.java / FrameReader.java
├── tests/RowMatcherTest.java
├── tools/
│   ├── bootstrap.sh
│   ├── build.sh
│   └── check-rom.sh
└── docs/
    ├── ANALYSIS.md
    └── COMPATIBILITY.md
```

## Uninstall

Disable the module in LSPosed and reboot. The module does not modify system files.

## License

This project is licensed under GPL-3.0-only.

- The full license text is in [`LICENSE`](LICENSE).
- Copyright and distribution notices are in [`NOTICE`](NOTICE).
- Source files carry `SPDX-License-Identifier: GPL-3.0-only`.
- The build packs `LICENSE` and `NOTICE` into the APK under `assets/`.

When distributing the project, follow the source-availability and redistribution requirements of GPLv3.

## Author

[liam-hyl](https://github.com/liam-hyl)
