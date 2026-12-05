# Native LongScreenshot

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://github.com/liam-hyl/Native-LongScreenshot/blob/main/LICENSE)

A native-looking **Long screenshot** button for the LineageOS screenshot preview. It is injected
next to the pencil ("Edit") action; tapping it scrolls the page, captures every viewport, stitches
them into one long image and hands it back to the very same native preview — crop, save, share and
edit keep working.

The module runs **inside SystemUI** (LSPosed), which already holds `INJECT_EVENTS` and
`READ_FRAME_BUFFER`: no root shell, no Shizuku, no accessibility service, no MediaProjection. It
does not modify `SystemUI.apk`, so OTA updates keep working and the native screenshot flow stays
untouched.

```
Screenshot → native preview (save/cancel/share/edit) → "Long screenshot" → auto scroll + stitch
           → native preview (long image) → saved to Pictures/Screenshots
```

> **Prerequisite:** enable **Click to partial screenshot** in Settings → System → Buttons.
> Without it a screenshot goes straight to the auto-save flow instead of the full preview this
> module hooks, so no long-screenshot button will appear.

## Features

- Same-style button next to "Edit" (reuses SystemUI's own background, tint, padding and icon).
- Automatic scrolling + per-screen capture + stitching; the result is put back into the **same**
  native preview, so the native crop / save / share / edit actions keep working.
- **Middle safe band** stitching: app bottom bars, tab bars and floating buttons are never
  repeated in the long image.
- Tolerates dynamic content (collapsing toolbars, video/GIF) with a peak-margin matcher.
- **Volume key stops the capture** — the key is consumed in system_server: volume does not change
  and no panel appears. There is no notification and no other stop control.
- Height limit is **measured**, not guessed: the module probes `GL_MAX_TEXTURE_SIZE` and keeps the
  stitched image below the GPU layer limit, which is what prevents fully black saved PNGs.
- 7 JVM unit tests for the offset matcher; the build needs no Gradle.

## Requirements

| Item | Requirement |
|---|---|
| ROM | LineageOS 24 (Android 17) — **verified**; LineageOS 22/23 — experimental |
| Framework | LSPosed (legacy Xposed API 82); KernelSU or Magisk |
| Setting | **Click to partial screenshot** enabled (Settings → System → Buttons) |

## Install

1. Install the APK from [Releases](https://github.com/Xposed-Modules-Repo/win.liamhui.longscreenshot/releases).
2. LSPosed Manager → Modules → **Native LongScreenshot** → enable.
3. Scopes (**both required**): **System UI** (`com.android.systemui`) and **System Framework**
   (`android`).
4. **Reboot** — the system_server hook is only injected at boot.

Verify with `adb logcat -s LongSS`; after taking a screenshot you should see
`hook installed: com.android.systemui.screenshot.scroll.LongScreenshotActivity#onCreate`.

## Usage

1. Take a screenshot (Power + Volume Down) — the native preview opens.
2. Tap the new **double-chevron** button to the left of "Edit".
3. The preview goes to the background and the current app scrolls up screen by screen. **Do not
   touch the screen while this runs.** To stop early **press a volume key** — the key is consumed
   (volume unchanged, no panel) and what was captured so far is stitched and shown.
4. The preview returns with the long image: drag the handles to crop, **Save** writes
   `Pictures/Screenshots/Screenshot_<time>_<app>.png`, Share / Edit behave like the native ones.

## Compatibility

| LineageOS | Android | Status |
|---|---|---|
| **24.x** | 17 | **Verified** |
| 22.x – 23.x | 15 – 16 | Experimental: same preview flow, capture API fallback |
| 21.x and older | ≤ 14 | Not supported (different screenshot flow) |
| LineageOS-based ROMs | — | Untested — please test it yourself |
| Non-LineageOS ROMs | — | Not supported; the module fails safe |

The module is architecture independent (pure dex). On unsupported ROMs it simply does not inject —
no crash, native screenshots unaffected.

## Known limitations

- Captures **downward from the current viewport** (no scroll-to-top, to avoid pull-to-refresh).
- One image is capped by the GPU layer limit (`GL_MAX_TEXTURE_SIZE − 512`, ≈15,900 px on a 16k
  GPU); longer pages are truncated.
- Vertical scrolling only.
- `FLAG_SECURE` screens capture black (the module reports it and restores the preview).
- Heavily animated pages can confuse the stitcher.

## Troubleshooting

| Symptom | Fix |
|---|---|
| No long-screenshot button | Make sure **Click to partial screenshot** is enabled and screenshots open the full preview; then check `adb logcat -s LongSS` |
| "System Framework scope required" toast | Enable `android` in LSPosed and reboot |
| Capture says the page does not scroll | The app underneath is not scrollable |
| Saved image fully black | Should not happen: the height is capped below the GPU limit — report it with the log |
| Repeated / missing rows | Dynamic content; retry on a static page |

## Links

- **Source code, issues, full documentation:** <https://github.com/liam-hyl/Native-LongScreenshot>
- **Changelog:** <https://github.com/liam-hyl/Native-LongScreenshot/blob/main/CHANGELOG.md>
- **中文说明:** <https://github.com/liam-hyl/Native-LongScreenshot/blob/main/README.zh-CN.md>

## 中文速览

在 LineageOS 截图预览界面「编辑」按钮左侧注入一个同风格的「长截屏」按钮：点击后自动滚动、
连续截图、拼接，回到**同一个原生预览**继续裁剪 / 保存 / 分享 / 编辑。

- **前置**：设置 → 系统 → 按键 → 打开「点击进行局部截图」；
- **安装**：装 APK → LSPosed 启用 → 作用域勾「系统界面」+「系统框架」→ 重启；
- **停止**：滚动中按音量键（音量不变、无面板），没有通知栏；
- **限制**：从当前视口向下截、单图上限约 15,900 px、仅纵向滚动；
- **兼容**：LineageOS 24 已验证，22/23 实验性，基于 LOS 的 ROM 请自行测试。

## License

**GPL-3.0-only** — see the [LICENSE](https://github.com/liam-hyl/Native-LongScreenshot/blob/main/LICENSE)
and [NOTICE](https://github.com/liam-hyl/Native-LongScreenshot/blob/main/NOTICE) in the source
repository.
