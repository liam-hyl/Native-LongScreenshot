# Native-LongScreenshot

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**English** · [中文](README.zh-CN.md)

An LSPosed module that adds a native-looking **"Long screenshot"** button next to the pencil
("Edit") action of the LineageOS screenshot preview. Tap it and the module scrolls the page,
captures every viewport, stitches them into one long image and hands it back to the very same
native preview — crop, save, share and edit keep working, and the file lands in the system
gallery.

> **Prerequisite:** enable **Click to partial screenshot** in Settings → System → Buttons.
> Without it a screenshot goes straight to the auto-save flow instead of the full preview this
> module hooks, so no long-screenshot button will appear.

```
Screenshot → native preview (save/cancel/share/edit) → "Long screenshot" → auto scroll + stitch
           → native preview (long image) → saved to Pictures/Screenshots
```

The module is injected at runtime by LSPosed. It does **not** modify `SystemUI.apk`, and it needs
**no root shell, no Shizuku, no accessibility service and no MediaProjection**: inside the SystemUI
process the ROM's own `com.android.systemui` package already holds
`android.permission.INJECT_EVENTS` and `READ_FRAME_BUFFER`.

---

## Requirements

| Item | Requirement |
|---|---|
| Device | LineageOS 24.0 (Android 17) is verified; LineageOS 22/23 (Android 15/16) are experimental, see **Compatibility** below |
| Framework | LSPosed (legacy Xposed API 82), with KernelSU or Magisk |

## Compatibility

The module targets the LineageOS screenshot implementation, not a specific Android version:

| LineageOS | Android | Status |
|---|---|---|
| **24.x** | 17 | **Verified** |
| 22.x – 23.x | 15 – 16 | Experimental: same preview flow (`screenshot.scroll.*`); the capture API is bound through the `android.window.ScreenCapture` fallback and has not been tested on hardware |
| 21.x and older | ≤ 14 | Not supported: the screenshot flow differs (floating chip instead of the full preview activity) |
| LineageOS-based ROMs (crDroid, other forks) | — | **Untested — please test it yourself.** They usually inherit the same screenshot code, but nothing is guaranteed; check the log and the button before relying on it |
| Non-LineageOS ROMs (AOSP/Pixel, MIUI, OneUI, ColorOS, …) | — | Not supported (a different screenshot implementation); the module fails safe (no injection, no crash, native screenshot untouched) |

The module is architecture independent (pure dex). It needs a SystemUI that holds
`INJECT_EVENTS`, `READ_FRAME_BUFFER` and `WRITE_SECURE_SETTINGS` (all AOSP-derived SystemUI builds do).

## Installation

1. Install `Native-LongScreenshot-*.*.*.apk`.
   **Upgrading from 2.x:** the application id changed to `win.liamhui.longscreenshot`, so uninstall
   the old APK first — LSPosed will list the new module separately and its scopes must be selected
   again.
2. Open **LSPosed Manager → Modules → Native LongScreenshot** and enable the module.
3. Select its scopes. The module declares the recommended scopes through `xposedscope`, so the
   module page offers them directly: **System UI** (`com.android.systemui`) **and**
   **System Framework** (`android`). **Both are required**: the System Framework hook implements
   the volume-key stop, and after boot the module verifies that it is loaded (it refuses to start
   with a toast when the hook is missing, instead of running a capture that cannot be stopped).
4. Reboot (or at least restart SystemUI so LSPosed re-injects: `killall com.android.systemui`).

### Verifying the injection

```bash
adb logcat -s LongSS
```

After pressing the screenshot key you should see something like:

```
I LongSS: load package=com.android.systemui process=com.android.systemui:screenshot sdk=37 ...
I LongSS: hook installed: com.android.systemui.screenshot.scroll.LongScreenshotActivity#onCreate
I LongSS: long-screenshot button injected (parent=androidx.constraintlayout.widget.ConstraintLayout, editId=...)
```

No `LongSS` line at all means: module disabled, scope not selected, or SystemUI was not restarted.

## Usage

1. Press Power + Volume Down. The native preview appears (save/cancel at the top left, the pencil
   "Edit" action at the bottom right).
2. Tap the new **double-chevron icon** to the left of "Edit".
3. The preview goes to the background and the current app scrolls up screen by screen; **do not
   touch the screen while this runs**. To stop early **press a volume key**: the key is consumed
   in system_server (no volume change, no panel) and the captured part is stitched and shown.
   There is no notification and no other stop control.
4. The preview comes back to the foreground with the stitched long image:
   - drag the top/bottom handles to crop;
   - "Save" writes `Pictures/Screenshots/Screenshot_<time>_<app>.png`, visible in the gallery
     immediately;
   - "Share / Edit / Cancel" behave exactly like the native ones.

## How it works

| Step | Implementation | Why |
|---|---|---|
| Injection point | Hook `com.android.systemui.screenshot.scroll.LongScreenshotActivity#onCreate` and add the button as a sibling of `R.id.edit` in the same `ConstraintLayout` | that activity is the only class inflating `res/layout/long_screenshot.xml` (a single reference to the layout id in the whole dex) |
| Button style | Reuse `edit`'s `background` (`screenshot_edit_background`, 16dp radius), `imageTintList`, 16dp padding and 56dp size; icon from SystemUI's own `ic_screenshot_scroll` | verified pixel by pixel against a reference screenshot: 56dp FAB, 16dp bottom/end margins, 48dp pills with a 4dp background inset |
| Screenshot | Reflect `IWindowManager.captureDisplay(displayId, CaptureArgs, listener)` using `android.window.ScreenCaptureInternal` (Android 17) or `android.window.ScreenCapture` (Android 14–16) | identical to SystemUI's own `ImageCaptureImpl.captureDisplay` |
| Scrolling | Reflect `IInputManager.injectInputEvent(MotionEvent, 0)` with a complete DOWN → MOVE* → hold → UP gesture | SystemUI is already granted `android.permission.INJECT_EVENTS` (`granted=true`) |
| Stitching | Row-signature matching of the overlap, append only newly revealed content, incremental RGB_565 composition, 8 JVM unit tests | `RowMatcher` / `FrameStitcher` / `CompositeBuffer` + `tests/RowMatcherTest.java` |
| Safe band | New content is only appended from the **upper 55% of the usable height**; app bottom bars, tab bars and floating buttons stay below that line and can never be repeated in the long image. What remains below the line is taken once from the last frame | common practice for pure pixel stitching |
| Result preview | Reuse the live `ScrollCaptureController$BitmapScreenshot` instance, replace its `mBitmap`/`mBitmapDrawable` and put it back into `LongScreenshotData`, or simply swap `mPreview`'s drawable in place | the class' fields are public, the dex declares no constructor, and SystemUI itself uses it to show single-page screenshots |
| Saving | Native `ImageExporter` → MediaStore `Pictures/Screenshots`, file name includes the app name | `ImageExporter.SCREENSHOTS_PATH` |

## Known limitations

- **Captures downward from the current viewport.** It does not jump back to the top of the page
  (that would risk triggering pull-to-refresh on pages already at the top). Scroll to the top
  manually if you need the whole page.
- One long image is capped by the **GPU layer limit**, not by the heap: SystemUI exports the
  preview through `HardwareRenderer.createHardwareBitmap`, and a layer taller than the GPU maximum
  texture size renders as a **black** PNG. The module probes `GL_MAX_TEXTURE_SIZE` once per
  `:screenshot` process (a throw-away EGL context created on the capture thread, result cached in
  memory; logged as `GPU GL_MAX_TEXTURE_SIZE=… -> max stitched height=…`), keeps 512 px of margin and falls back to
  16 000 px if probing fails — on a 16k-limit GPU that is ≈15 900 px (≈6 screens). Longer pages
  are truncated and still exported normally.
- Vertical scrolling only. Horizontal lists and `ViewPager`-style paging are not supported.
- `FLAG_SECURE` screens (banking, password fields) capture as black; the module reports
  "the frame is empty" and restores the original preview.
- Continuous animation (video, GIF, scrolling tickers) can confuse the overlap matcher; static
  pages work best.
- Depends on SystemUI private class/field names. If a major ROM update renames them the module
  **gives up instead of crashing** and says why in the log.

## Troubleshooting

| Symptom | Action |
|---|---|
| Tapping the button says the System Framework scope is required | Enable **System Framework** (`android`) in LSPosed and reboot — the system_server hook is only injected at boot. The module refuses to start without it so a capture can never get stuck |
| No "recommended scope" in the LSPosed module page | Make sure you installed 1.0.1+ (its manifest contains `xposedscope`); if your LSPosed build never shows recommended scopes, select "System UI / com.android.systemui" manually |
| No long-screenshot button in the preview | First make sure **Click to partial screenshot** is enabled (Settings → System → Buttons) and that screenshots really open the full preview. Then check `adb logcat -s LongSS`: no log at all → scope/restart problem; `edit button not found` → the ROM changed the layout, see `docs/ANALYSIS.md` |
| Tap does nothing / no scrolling | The app may simply not scroll (you get a toast), or the screen is `FLAG_SECURE` |
| "Long screenshot failed" after scrolling | Since 1.0.4 the preview is backgrounded, captured, and brought back with the image swapped in place; if the task cannot be restored the image is written straight to the gallery (the old relaunch path made the `:screenshot` process exit). Look for `task-front methods:`, `preview brought back in place` and `bestOffset/bestMismatch` in `adb logcat -s LongSS` |
| Repeated or missing rows in the stitched image | The page contains dynamic content; increase `CaptureConfig.settleMs` or decrease `swipeDistance` and rebuild |
| Saving fails | Check the `LongSS` log; the module falls back to writing to MediaStore directly and finally toasts a failure |
| Want the full process | `adb logcat -s LongSS` logs every frame: `frame N offset=... appendedRows=...` |

## Building

```bash
# 1. Prepare the toolchain (≈800 MB the first time; reused automatically afterwards)
bash tools/bootstrap.sh
#    or reuse a toolchain that already exists elsewhere:
#    LONGS_SCREENSHOT_TOOLCHAIN=/path/to/other/.toolchain bash tools/bootstrap.sh

# 2. Build + run the JVM unit tests + sign
bash tools/build.sh
# artefact: dist/Native-LongScreenshot-3.0.0.apk
```

The chain is `aapt2 link → javac (Java 8) → d8 (min-api 30) → zipalign → apksigner`; no Gradle or
Android Studio required. `tools/build.sh` first compiles and runs `tests/RowMatcherTest.java`
(pure-JVM tests for the offset matcher) and aborts on failure.

> Note: the platform `android.jar` used for compilation does not contain
> `java.lang.invoke.LambdaMetafactory`, so the module sources use anonymous inner classes instead
> of lambdas. Keep it that way when adding code.

## Project layout

```
lsposed-module/
├── AndroidManifest.xml                # xposedmodule metadata + assets/xposed_init
├── assets/xposed_init                 # win.liamhui.longscreenshot.ModuleEntry
├── res/values/arrays.xml              # xposedscope: com.android.systemui + android
├── src/main/java/win/liamhui/longscreenshot/
│   ├── ModuleEntry.java               # IXposedHookLoadPackage; hooks LongScreenshotActivity and system_server volume keys
│   ├── PreviewInjector.java           # injects the "Long screenshot" button (same style, ConstraintLayout constraints)
│   ├── CaptureController.java         # session: background preview → stable frame → swipe/capture/stitch → preview
│   ├── ScreenCaptureApi.java          # reflective IWindowManager.captureDisplay
│   ├── GestureInjector.java           # reflective IInputManager.injectInputEvent
│   ├── FrameSignature / RowMatcher    # pure-Java row signatures and offset matching (unit tested)
│   ├── FrameStitcher / CompositeBuffer # stitching and memory ceiling
│   ├── NativePreview.java             # in-place preview reuse / gallery fallback
│   ├── MediaStoreSaver.java           # direct gallery save (fallback)
│   ├── CaptureControl.java            # stop receiver + capture window (no notification)
│   ├── StopChannel.java               # capture-window handshake + system_server hook marker
│   ├── GpuLimits.java                 # probes GL_MAX_TEXTURE_SIZE for the export height cap
│   ├── Tasks.java                     # brings the preview task back to the front
│   ├── SystemUiFacade.java            # activity field / insets / intent reflection
│   ├── Reflect.java / ModuleLog.java / Ui.java / CaptureConfig.java / Bitmaps.java / FrameReader.java
├── tests/RowMatcherTest.java
├── tools/bootstrap.sh
├── tools/build.sh
└── docs/ANALYSIS.md                   # decompilation evidence and hook rationale
```

## Uninstalling

Disable the module in LSPosed Manager and reboot; the module does not touch any system file.

## License

This project — source code, build scripts, documentation and the APK — is released under the
**GNU General Public License v3.0**:

- full text in [`LICENSE`](LICENSE), copyright and distribution notice in [`NOTICE`](NOTICE);
- every source file starts with `SPDX-License-Identifier: GPL-3.0-only`;
- the build puts `LICENSE` and `NOTICE` into the APK under `assets/`.

GPLv3 in short: if you distribute binaries you must also make the corresponding source available;
modified versions must stay under GPLv3; no additional restrictions may be added.

## Author

[liam-hyl](https://github.com/liam-hyl)
