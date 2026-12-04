# LongScreenshot SystemUI v1.0.14

Stability release: the **System Framework scope is now mandatory**, the progress notification is
gone, and a false "volume key" trigger that could abort healthy captures is fixed.

## Highlights

- **No more self-aborting captures.** The module used to treat any `VOLUME_CHANGED_ACTION`
  broadcast as a stop request; other apps and the system change stream volumes all the time, and
  the module's own volume restore fed the loop. That fallback listener is removed (v1.0.13).
- **System Framework (package `android`) is required.** After boot the `PhoneWindowManager` hook
  writes `longscreenshot_hook_at` from `systemReady()`; the module compares it with the boot time
  and refuses to start with a toast when the hook is missing — so a capture can never get stuck
  without a way to stop it.
- **No notification anywhere.** The volume key (consumed in system_server, volume untouched, no
  panel) is the only way to stop early.
- **Real task-front API.** This build exposes
  `moveTaskToFront(IApplicationThread, String, int, int, Bundle)`; the module now uses it and only
  falls back to `FLAG_ACTIVITY_REORDER_TO_FRONT` if it fails.
- **Measured export limit.** `GL_MAX_TEXTURE_SIZE` is probed once per `:screenshot` process
  (`GPU probe ok: GL_MAX_TEXTURE_SIZE=16384 -> max stitched height=15872`) and the stitched height
  is capped below it, which is what prevents fully black saved images.

## Install

1. Install `LongScreenshot-SystemUI-1.0.14.apk`.
2. LSPosed Manager → Modules → **LongScreenshot (SystemUI)** → enable.
3. Scopes (**both required**): **System UI** (`com.android.systemui`) and
   **System Framework** (`android`).
4. **Reboot** — the system_server hook is only injected at boot.

Verify in `adb logcat | grep -i longss`:

```
I LongSS: system_server hook marked active
I LongSS: GPU probe ok: GL_MAX_TEXTURE_SIZE=16384 -> max stitched height=15872
I LongSS: brought preview task to front via moveTaskToFront/5
```

Full instructions: [README](https://github.com/liam-hyl/LongScreenshot-SystemUI#readme) ·
History: [CHANGELOG](https://github.com/liam-hyl/LongScreenshot-SystemUI/blob/main/CHANGELOG.md)

**License:** GPL-3.0-only.
