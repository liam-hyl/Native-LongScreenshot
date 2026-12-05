# Native-LongScreenshot v3.0.0

**The application id changed** so the module can be listed in the Xposed Modules Repository.
There are no functional changes.

## Why

The repository requires an application id under a namespace you can prove you own. The domain
`liamhui.win` is verified with the TXT record `lsposed-modules-repo-verification=liam-hyl`, so the
package is now:

```
com.longscreenshot.systemui   →   win.liamhui.longscreenshot
```

Entry point: `win.liamhui.longscreenshot.ModuleEntry`. The `LongSS` log tag and the secure-settings
keys (`longscreenshot_capture_until`, `longscreenshot_hook_at`) are unchanged.

## Upgrading (required steps)

Because the application id changed, 2.x and 3.0.0 are two different apps:

1. Uninstall the old `Native-LongScreenshot-2.x.apk` (or disable it in LSPosed first).
2. Install `Native-LongScreenshot-3.0.0.apk`.
3. LSPosed Manager → Modules → **Native LongScreenshot** → enable.
4. Scopes (**both required**): **System UI** (`com.android.systemui`) and **System Framework**
   (`android`).
5. Reboot.

## Unchanged

- Requirements: LineageOS 22–24 (24 verified), LSPosed (legacy Xposed API 82), KernelSU or Magisk.
- Enable **Click to partial screenshot** in Settings → System → Buttons.
- Volume key stops the capture; there is no notification.

**License:** GPL-3.0-only.
