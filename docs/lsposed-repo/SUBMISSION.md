# Xposed Modules Repository submission

1. Make sure the TXT record `lsposed-modules-repo-verification=liam-hyl` exists on `liamhui.win`
   (verified: it is live).
2. Open <https://modules.lsposed.org/submission> and submit (or open an issue in
   <https://github.com/Xposed-Modules-Repo/submission>):

   Title:

   ```
   [submission] win.liamhui.longscreenshot
   ```

   Description:

   ```
   Native LongScreenshot — a native-looking long-screenshot button in the LineageOS screenshot
   preview. It injects next to "Edit", scrolls the page, captures and stitches the viewports and
   returns the long image to the same native preview (crop / save / share / edit). Runs inside
   SystemUI; no root/Shizuku/accessibility. Requires enabling "Click to partial screenshot"
   (Settings → System → Buttons).

   Verified on LineageOS 24 (Android 17). LineageOS 22/23 are experimental.
   Source: https://github.com/liam-hyl/Native-LongScreenshot
   License: GPL-3.0-only
   ```

3. Accept the maintainer invitation for `Xposed-Modules-Repo/win.liamhui.longscreenshot`.
4. Fill the bot-created repository:
   - Description: `Native LongScreenshot`
   - `SUMMARY`  ← copy from `docs/lsposed-repo/SUMMARY`
   - `README.md` / `README.zh-CN.md` / `LICENSE` / `NOTICE` ← copy verbatim from the repository root
   - do **not** push source code there
   - create a release with the APK: title `3.0.0`, tag `18-3.0.0`, body = changelog,
     asset = `Native-LongScreenshot-3.0.0.apk`, homepage = the source repository
5. Wait for the index build (up to 3 working days).
