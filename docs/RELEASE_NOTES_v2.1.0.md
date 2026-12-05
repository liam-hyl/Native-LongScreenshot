# Native-LongScreenshot v2.1.0

Adds a capture-API fallback so LineageOS 22/23 (Android 15/16) are no longer blocked at the
screenshot step.

## What changed

- Android 17 (LineageOS 24) moved the capture class to
  `android.window.ScreenCaptureInternal`; Android 14–16 (LineageOS 21–23) still use the public
  `android.window.ScreenCapture`. The module now binds whichever exists and logs the result:

  ```
  I LongSS: ScreenCaptureApi ready via android.window.ScreenCaptureInternal (IWindowManager=…)
  ```

  or `… unavailable: java.lang.ClassNotFoundException …` when it falls through to the next one.
- The unused `ActionIntentCreator` plumbing was removed (the preview is updated in place).

## Compatibility

| LineageOS | Android | Status |
|---|---|---|
| 24.x | 17 | Verified |
| 22.x – 23.x | 15 – 16 | Experimental, same preview flow, capture fallback added |
| 21.x and older | ≤ 14 | Not supported (different screenshot flow) |

LineageOS-based ROMs (crDroid and other forks) are **unverified** — they usually inherit the same
screenshot code, but please test them yourself and check the log before relying on the module.
Non-LineageOS ROMs are not supported; the module fails safe (no injection, no crash).

## Install

1. Install `Native-LongScreenshot-2.1.0.apk`.
2. LSPosed Manager → Modules → **Native LongScreenshot** → enable.
3. Scopes (**both required**): **System UI** (`com.android.systemui`) and
   **System Framework** (`android`).
4. **Reboot** — the system_server hook is only injected at boot.

Full instructions: [README](https://github.com/liam-hyl/Native-LongScreenshot#readme) ·
History: [CHANGELOG](https://github.com/liam-hyl/Native-LongScreenshot/blob/main/CHANGELOG.md)

**License:** GPL-3.0-only.
