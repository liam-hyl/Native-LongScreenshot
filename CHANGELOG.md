# Changelog

All notable changes to **Native-LongScreenshot** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project
adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [3.0.1] - 2026-12-10

### Fixed
- Light surfaces (near-white backgrounds such as the Settings app) came out slightly green in the
  stitched image: the composite buffer used `RGB_565`, whose 5/6/5-bit channels push some light
  grays a few levels towards green. The composite buffer config now follows the captured frames
  (`ARGB_8888` for 8888 frames), and `RGB_565` is used only for 565 frames or when the 8888
  allocation fails. The first frame also produces a one-line device profile in the log: model,
  SDK, `GL_MAX_TEXTURE_SIZE`, export cap, capture API, frame config and color space
  (`device: ...`), followed by `composite buffer <w>x<h> ... (frames ...)`.

## [3.0.0] - 2026-12-05

### Changed
- **Application id changed** from `com.longscreenshot.systemui` to `win.liamhui.longscreenshot`
  (domain-verified namespace for the Xposed Modules Repository listing). This is a different app:
  uninstall 2.x first, install 3.0.0, re-enable the module in LSPosed, select both scopes and
  reboot.
- Xposed entry point moved to `win.liamhui.longscreenshot.ModuleEntry`; the `LongSS` log tag and
  the secure-settings keys (`longscreenshot_capture_until`, `longscreenshot_hook_at`) are
  unchanged, so nothing else needs reconfiguring.

## [2.1.0] - 2026-12-05

### Added
- Capture-API fallback for Android 14–16 (LineageOS 21–23): the module binds
  `android.window.ScreenCaptureInternal` on Android 17 and falls back to the public
  `android.window.ScreenCapture` elsewhere. The class actually used is logged:
  `ScreenCaptureApi ready via android.window.ScreenCaptureInternal …`.

### Changed
- Removed the unused `ActionIntentCreator` plumbing (the preview is replaced in place, nothing
  relaunches the activity any more), which also removes a hard dependency on a field that
  LineageOS 22 does not have.

### Notes
- LineageOS 24 (Android 17) stays the only hardware-verified target; LineageOS 22/23 share the same
  preview classes and flow but are untested.

## [2.0.0] - 2026-12-04

### Changed
- Project renamed from **LongScreenshot-SystemUI** to **Native-LongScreenshot**: GitHub repository,
  APK file name and the app label shown by LSPosed. The application id
  (`com.longscreenshot.systemui`) and every behaviour are unchanged, so this is a drop-in update
  (installing over 1.0.14 keeps the LSPosed configuration).

## [1.0.14] - 2026-12-04

### Changed
- **The System Framework scope (`android`) is now mandatory.** After boot the system_server hook
  writes `longscreenshot_hook_at` from `PhoneWindowManager.systemReady()`; the module compares it
  with the boot time and refuses to start a capture (with a toast) when the hook is missing, so
  there can never be a capture that cannot be stopped.
- **The progress notification is gone.** Volume key is the only way to stop early; nothing is
  posted to the shade.

### Removed
- `CaptureNotifier` (notification, "Stop" action and the volume-changed fallback listener).

## [1.0.13] - 2026-12-04

### Fixed
- A capture could stop by itself a few seconds after starting even when **no volume key was
  pressed**: the module treated *any* `VOLUME_CHANGED_ACTION` broadcast (other apps or the system
  changing stream volumes) as a stop request, and its own volume restore fed that loop. The
  fallback listener is removed; volume-key stop is driven exclusively by the system_server hook.

### Added
- Support for the 5-argument
  `IActivityTaskManager.moveTaskToFront(IApplicationThread, String, int, int, Bundle)` used on this
  build (discovered from the runtime log), so the preview task is brought back through the real API
  before falling back to `FLAG_ACTIVITY_REORDER_TO_FRONT`.

## [1.0.12] - 2026-12-04

### Changed
- Clearer GPU-probe logging: `GPU probe ok: GL_MAX_TEXTURE_SIZE=… -> max stitched height=…` on
  success, `GPU probe failed (reason above), falling back to …` on failure.
- Every session now logs its effective settings, so the limit can be verified without scrolling
  back to the one-time probe line:
  `capture config: maxHeight=… gpuMaxTexture=… swipe=… settle=…`.

## [1.0.11] - 2026-12-04

### Changed
- The GPU probe now runs on the capture worker thread instead of the click handler (it used to
  create the EGL context on the UI thread). No functional change otherwise: the probe runs once
  per `:screenshot` process and the result is cached in a static field.

## [1.0.10] - 2026-12-04

### Changed
- The stitched-height limit is no longer a hard-coded 16 000 px. `GpuLimits` probes
  `GL_MAX_TEXTURE_SIZE` with a throw-away EGL pbuffer context at the start of a session and keeps
  512 px of margin (the value is logged as `GPU GL_MAX_TEXTURE_SIZE=… -> max stitched height=…`);
  the memory budget still applies on top. Probing failure falls back to 16 000 px.

## [1.0.9] - 2026-12-04

### Fixed
- Saved long screenshots could be **completely black** even though the preview showed the image.
  The limit is the GPU, not the heap: SystemUI exports the preview through
  `HardwareRenderer.createHardwareBitmap`, and a layer taller than the GPU maximum texture size
  (16384 on this device) cannot be created, so the PNG came out black while the preview — which is
  only scaled on screen — looked fine.

### Changed
- Maximum stitched height 20 000 → **16 000 px**, safely below the GPU layer limit, with the
  reason documented in `CaptureConfig`.

## [1.0.8] - 2026-12-04

### Added
- The recommended scope now declares **both** `com.android.systemui` and `android`, so LSPosed
  offers the System Framework scope in one tap (required for the volume-key takeover).
- Diagnostics for the volume-key handshake: `volume-key capture window published … (read back …)`
  on the SystemUI side and `LongSS: volume key … consume=…` on the system_server side.

### Changed
- Maximum stitched height doubled: 10 000 px → **20 000 px** (≈7 screens).

## [1.0.7] - 2026-12-04

### Added
- `toleratesDynamicContent` regression test (8 JVM tests in total).

### Changed
- Frame matching tolerates dynamic content (video/GIF, collapsing toolbars): mismatch ceiling
  raised from 25 % to 45 %, plus a peak-margin check (the best offset must beat every far-away
  candidate by at least 10 %), 64 sampled rows and lower-half sampling.
- Settle delay 420 ms → 600 ms so toolbar collapse animations finish before a frame is captured.

## [1.0.6] - 2026-12-04

### Added
- Volume-key takeover in system_server: `PhoneWindowManager#interceptKeyBeforeQueueing` consumes
  volume keys while a capture runs (requires the **System Framework** scope), so the volume never
  changes and no volume panel appears. A 120 s deadline in secure settings prevents the keys from
  staying swallowed if the capture process dies.

### Changed
- Stitching now uses a middle **safe band** (upper 55 % of the usable height): app bottom bars,
  tab bars and floating buttons stay below the line and can never be appended repeatedly. What is
  left below the line is taken once from the last frame.

## [1.0.5] - 2026-12-04

### Added
- Volume key stops the capture; without the System Framework scope the volume change is restored
  immediately.

### Fixed
- Captures stopped after a single screen: `FrameStitcher.step()` bailed out once the pending first
  frame had been recycled.

## [1.0.4] - 2026-12-04

### Changed
- The preview activity is sent to the back for the capture and brought forward again
  (`moveTaskToFront` / `moveRootTaskToFront` / `FLAG_ACTIVITY_REORDER_TO_FRONT`) with the image
  swapped in place. If the task cannot be restored, the image is saved straight to the gallery
  instead of relaunching the activity.

### Fixed
- The preview flashed and vanished: the relaunch path made `LongScreenshotActivity.onStart` finish
  immediately and the `:screenshot` process died right after, losing the screenshot.

## [1.0.3] - 2026-12-04

### Added
- In-place preview update, a "Stop" action on the progress notification, and an `onStart`
  diagnostic probe.

## [1.0.2] - 2026-12-04

### Changed
- Synthetic swipes hold still before `ACTION_UP` to kill fling momentum; smaller step, longer
  gesture, lower-band scoring, overshoot detection with baseline reset and step shrinking.

### Fixed
- Capture aborted with "the page does not scroll" although it scrolled: the fling carried the page
  past any overlap that could still be matched.

## [1.0.1] - 2026-12-04

### Added
- `xposedscope` metadata so LSPosed shows the recommended scope; resources are compiled into the
  APK instead of linking an empty resource table.

## [1.0.0] - 2026-12-04

### Added
- Initial release: button injection next to the native "Edit" action, screen capture through
  `IWindowManager.captureDisplay`, scroll injection through `IInputManager.injectInputEvent`,
  row-signature stitching with a JVM unit test, native preview reuse and gallery save.

[3.0.1]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v3.0.0...v3.0.1
[3.0.0]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v2.1.0...v3.0.0
[2.1.0]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v2.0.0...v2.1.0
[2.0.0]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.14...v2.0.0
[1.0.14]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.13...v1.0.14
[1.0.13]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.12...v1.0.13
[1.0.12]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.11...v1.0.12
[1.0.11]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.10...v1.0.11
[1.0.10]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.9...v1.0.10
[1.0.9]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.8...v1.0.9
[1.0.8]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.7...v1.0.8
[1.0.7]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.6...v1.0.7
[1.0.6]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.5...v1.0.6
[1.0.5]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.4...v1.0.5
[1.0.4]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.3...v1.0.4
[1.0.3]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.2...v1.0.3
[1.0.2]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.1...v1.0.2
[1.0.1]: https://github.com/liam-hyl/Native-LongScreenshot/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/liam-hyl/Native-LongScreenshot/releases/tag/v1.0.0
