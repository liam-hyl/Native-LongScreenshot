# Native-LongScreenshot v2.0.0

**The project is called Native-LongScreenshot now.** There are no code or behaviour changes in this
release — only the name:

- GitHub repository: `liam-hyl/Native-LongScreenshot` (the old URL redirects here);
- APK file name: `Native-LongScreenshot-2.0.0.apk`;
- App label shown by LSPosed: **Native LongScreenshot**.

The application id stays `com.longscreenshot.systemui`, so installing this APK over 1.0.14 keeps the
module enabled with the same scopes — no reconfiguration needed.

## Install

1. Install `Native-LongScreenshot-2.0.0.apk`.
2. LSPosed Manager → Modules → **Native LongScreenshot** → enable.
3. Scopes (**both required**): **System UI** (`com.android.systemui`) and
   **System Framework** (`android`).
4. **Reboot** — the system_server hook is only injected at boot.

What it does: a native-looking **Long screenshot** button next to "Edit" in the LineageOS screenshot
preview; it scrolls the page, captures and stitches, then returns the long image to the same native
preview (crop / save / share / edit). No notification, no root shell, no Shizuku.

Full instructions: [README](https://github.com/liam-hyl/Native-LongScreenshot#readme) ·
History: [CHANGELOG](https://github.com/liam-hyl/Native-LongScreenshot/blob/main/CHANGELOG.md)

**License:** GPL-3.0-only.
