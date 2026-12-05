# Native LongScreenshot

在 LineageOS 的**原生截图预览界面**里，「编辑」按钮左侧注入一个同风格的「长截屏」按钮。
点击后自动滚动、连续截图、拼接，完成后回到**同一个原生预览界面**展示长图，可以继续
**裁剪 / 保存 / 分享 / 编辑**，并保存到相册。

A native-looking **Long screenshot** button next to the "Edit" action of the LineageOS screenshot
preview. It scrolls the page, captures and stitches the viewports and returns the long image to the
very same native preview (crop / save / share / edit). No notification, no root shell, no Shizuku,
no accessibility service and no MediaProjection — the module runs inside SystemUI, which already
holds the required permissions.

## 前置条件 / Prerequisite

在「设置 → 系统 → 按键」中开启 **点击进行局部截图**；不开启时截图不会进入全屏预览，看不到按钮。

Enable **Click to partial screenshot** in Settings → System → Buttons — without it a screenshot
never opens the full preview this module hooks.

## 安装 / Install

1. 安装本页 Release 里的 APK。
2. LSPosed 管理器 → 模块 → **Native LongScreenshot** → 启用。
3. 作用域（两个都必需）：**系统界面**（`com.android.systemui`）与**系统框架**（`android`）。
4. 重启手机（系统框架 Hook 只在开机注入）。

## 兼容性 / Compatibility

| LineageOS | Android | 状态 / Status |
|---|---|---|
| 24.x | 17 | 已验证 / Verified |
| 22.x – 23.x | 15 – 16 | 实验性 / Experimental |
| 21.x 及更早 | ≤ 14 | 不支持 / Not supported |
| 基于 LineageOS 的 ROM | — | 未验证，请自行测试 / Untested, test it yourself |

模块与 CPU 架构无关（纯 dex）。失败时安全退出：不注入、不崩溃、不影响原生截图。

The module is architecture independent (pure dex) and fails safe.

## 链接 / Links

- 源码与完整文档 / Source & full docs: <https://github.com/liam-hyl/Native-LongScreenshot>
- 更新日志 / Changelog: <https://github.com/liam-hyl/Native-LongScreenshot/blob/main/CHANGELOG.md>
- 许可证 / License: GPL-3.0-only
