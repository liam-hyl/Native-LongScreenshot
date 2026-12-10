# Native-LongScreenshot

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

[English](README.md) · **中文**

为 LineageOS 局部截图预览界面添加长截屏按钮。点击后，模块会滚动当前应用、逐屏截图并拼接成长图。完成后，长图会显示在原来的截图预览界面中，可以继续裁剪、保存、分享或编辑。

截图保存到 `Pictures/Screenshots`。

> 使用前需要在「设置 → 系统 → 按键」中开启 **点击进行局部截图**。关闭后，截图会直接保存，不会进入预览界面。

```text
截图 → 截图预览 → 长截屏 → 自动滚动、截图和拼接
                              ↓
                         长图预览 → 保存
```

## 环境要求

| 项目 | 要求 |
|---|---|
| ROM | 已在 LineageOS 24.0（Android 17）上验证；其它 ROM 见下方兼容性说明 |
| 框架 | LSPosed（legacy Xposed API 82） |
| Root | KernelSU 或 Magisk |

## 兼容性

模块需要目标 ROM 同时满足以下条件：

1. 包含 `com.android.systemui.screenshot.scroll.LongScreenshotActivity`。该类存在于 AOSP 15 及更新版本中。
2. 包含 LineageOS 于 2022 年加入的局部截图补丁（[提交 `82fe7587`](https://github.com/LineageOS/android_frameworks_base/commit/82fe758736a82405bdf8b9caf893c28438101215)）。该补丁会让普通截图打开上述 Activity，并提供可替换的 `ScrollCaptureController$BitmapScreenshot`。AOSP 本身不包含此补丁。

如果 ROM 缺少第二项，普通截图只会显示 AOSP 的浮动 chip，不会启动预览 Activity，因此模块无法注入按钮。

| ROM | 状态 |
|---|---|
| LineageOS 24.x（Android 17） | 已验证 |
| LineageOS 22.x / 23.x（Android 15/16） | 尚未实机测试；代码路径相同，截图接口会回退到 `android.window.ScreenCapture` |
| LineageOS 21.x 及更早版本（Android 14 及以下） | 不支持；相关类位于 `screenshot` 包中，没有 `.scroll` 子包 |
| 其它包含该补丁的 ROM | crDroid 17.0、Evolution X（cnb/bka）、PixelOS（seventeen）、RisingOS Revived（sixteen）、DerpFest（16/17）、AICP（w16.2）、BlissRoms（xylobium）；尚未实机测试。可运行 `bash tools/check-rom.sh` 检查构建 |
| 不包含该补丁的 AOSP/Pixel 系 ROM | 不支持，包括 YAAP、CalyxOS、GrapheneOS、AOSPA、LMODroid 16+ 和 Pixel 官方系统。这些 ROM 使用 AOSP 截图 chip；部分系统已有自己的滚动截屏功能 |
| MIUI/HyperOS、One UI、ColorOS 等 | 不支持；模块不会注入按钮 |

模块使用纯 DEX，与 CPU 架构无关。目标 SystemUI 需要 `INJECT_EVENTS`、`READ_FRAME_BUFFER` 和 `WRITE_SECURE_SETTINGS` 权限，AOSP 系构建通常已具备这些权限。

兼容性检查依据和 ROM 源码调查见 [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md)。

## 安装

1. 安装 `Native-LongScreenshot-*.*.*.apk`。
   - 安装后，需要在 LSPosed 中重新启用模块并选择作用域。
2. 打开 LSPosed 管理器，在「模块」中启用 **Native LongScreenshot**。
3. 选择以下两个作用域：
   - **系统界面**：`com.android.systemui`
   - **系统框架**：`android`
4. 重启设备，或重启 SystemUI：

```bash
killall com.android.systemui
```

### 检查模块是否加载

运行：

```bash
adb logcat -s LongSS
```

截图后，日志中应出现类似内容：

```text
I LongSS: load package=com.android.systemui process=com.android.systemui:screenshot sdk=37 ...
I LongSS: hook installed: com.android.systemui.screenshot.scroll.LongScreenshotActivity#onCreate
I LongSS: long-screenshot button injected (parent=androidx.constraintlayout.widget.ConstraintLayout, editId=...)
```

如果没有 `LongSS` 日志，检查模块是否启用、作用域是否正确，以及 SystemUI 是否已重启。

## 使用方法

1. 按电源键和音量下键，打开截图预览。
2. 点击右下角编辑按钮左侧的双箭头按钮。
3. 预览界面会暂时退到后台，模块开始滚动当前应用并逐屏截图。截图过程中不要触碰屏幕。
4. 如需提前结束，按音量键即可。音量键事件会由 `system_server` 消费，不会改变音量或弹出音量面板；已截取的内容仍会进行拼接。
5. 完成后，截图预览会重新显示拼接结果。可以拖动上下边缘调整裁剪范围，再保存、分享或编辑。

保存路径：

```text
Pictures/Screenshots/Screenshot_<时间>_<应用>.png
```

## 实现方式

| 环节 | 实现 |
|---|---|
| 按钮注入 | Hook `LongScreenshotActivity#onCreate`，在 `long_screenshot.xml` 对应的 `ConstraintLayout` 中，将按钮添加为 `R.id.edit` 的同级 View |
| 按钮样式 | 复用编辑按钮的背景、色调和 padding，尺寸为 56dp；图标使用 `ic_screenshot_scroll` |
| 屏幕采集 | 通过 `IWindowManager.captureDisplay(displayId, CaptureArgs, listener)` 调用 `ScreenCaptureInternal`（Android 17）或 `ScreenCapture`（Android 14–16） |
| 滚动操作 | 通过 `IInputManager.injectInputEvent(MotionEvent, 0)` 注入 DOWN、MOVE 和 UP 事件 |
| 图像拼接 | 匹配相邻帧的重叠行，只追加新增部分；按帧的 `Bitmap.Config` 增量合成（`ARGB_8888`，帧本身是 `RGB_565` 或 8888 分配失败时才用 565）。相关类为 `RowMatcher`、`FrameStitcher` 和 `CompositeBuffer`，包含 9 个 JVM 测试 |
| 拼接范围 | 每帧只从可用高度上方 55% 的区域追加内容，减少底部导航栏、标签栏和悬浮按钮造成的重复；最后一帧再补入底部区域 |
| 预览回填 | 替换 `BitmapScreenshot` 中的 `mBitmap` / `mBitmapDrawable`，重新放入 `LongScreenshotData`；必要时直接替换 `mPreview` 的 drawable |
| 保存 | 优先使用 SystemUI 的 `ImageExporter` 保存到 MediaStore；失败时回退到模块自己的 MediaStore 保存逻辑 |

## 已知限制

- 从当前屏幕位置开始向下截取，不会自动回到页面顶部。需要截取整页时，请先手动滚动到顶部。
- 长图高度受 GPU 最大纹理尺寸限制。SystemUI 使用 `HardwareRenderer.createHardwareBitmap` 导出图片，超过 GPU 纹理尺寸的图层可能显示为黑色。
  - 模块会在 `:screenshot` 进程中检测 `GL_MAX_TEXTURE_SIZE`，并预留 512 px。
  - 检测失败时使用 16000 px 作为上限。
  - 例如，最大纹理尺寸为 16K 的设备，实际上限约为 15900 px，通常约 6 屏。超过上限的部分会被截断，但图片仍会正常导出。
- 目前只支持纵向滚动，不支持横向列表或 ViewPager 翻页。
- `FLAG_SECURE` 界面无法正常截图，通常会得到黑图；模块检测到空帧后会恢复原预览。
- 合成固定 8 位。帧保持自己的 `Bitmap.Config`（`ARGB_8888`，`RGB_565` 的帧保持 565）；更高位深（`RGBA_F16`、`RGBA_1010102`）不会保留，SystemUI 保存时 `HardwareRenderer.createHardwareBitmap` 生成的是 `RGBA_8888` 硬件位图，长图没有 HDR。
- 视频、GIF、滚动字幕等动态内容可能影响帧匹配和拼接结果。
- 模块依赖 SystemUI 的内部类名和字段。ROM 更新如果修改了这些实现，模块会记录日志并停止相关操作。

## 故障排查

| 问题 | 检查方法 |
|---|---|
| 提示需要系统框架作用域 | 在 LSPosed 中勾选 **系统框架**（`android`），然后重启设备。`system_server` 的 Hook 只会在开机时注入 |
| LSPosed 没有显示推荐作用域 | 使用 1.0.1 或更新版本。旧版本可以手动选择系统界面作用域 |
| 预览界面没有长截屏按钮 | 确认已开启 **点击进行局部截图**；运行 `bash tools/check-rom.sh` 检查 ROM 是否包含所需补丁；再查看 `adb logcat -s LongSS` |
| 日志中没有模块记录 | 检查模块启用状态、LSPosed 作用域和 SystemUI 是否重启 |
| 日志出现 `edit button not found` | ROM 的截图预览布局可能已修改，参考 [`docs/ANALYSIS.md`](docs/ANALYSIS.md) |
| 点击按钮后没有滚动 | 确认当前页面可以滚动；`FLAG_SECURE` 页面无法截图 |
| 截图完成后提示失败 | 检查 `task-front methods:`、`preview brought back in place` 和 `bestOffset/bestMismatch` 等日志。若预览无法恢复，模块会尝试直接保存图片 |
| 拼接出现重复或缺失 | 动态页面可能影响匹配。可调整 `CaptureConfig.settleMs` 或减小 `swipeDistance` 后重新构建 |
| 保存失败 | 查看 `LongSS` 日志。模块会尝试回退到 MediaStore 保存 |

查看完整截图过程：

```bash
adb logcat -s LongSS
```

每帧会记录一条日志，例如 `frame N offset=... appendedRows=...`。

## 构建

首次构建前，运行工具链初始化脚本（约需下载 800 MB；后续构建会复用）：

```bash
bash tools/bootstrap.sh
```

如需使用已有工具链：

```bash
LONGS_SCREENSHOT_TOOLCHAIN=/path/to/other/.toolchain bash tools/bootstrap.sh
```

构建 APK、运行 JVM 测试并签名：

```bash
bash tools/build.sh
```

生成文件：

```text
dist/Native-LongScreenshot-3.0.1.apk
```

构建流程：

```text
aapt2 link → javac (Java 8) → d8 (min-api 30) → zipalign → apksigner
```

不需要 Gradle 或 Android Studio。`tools/build.sh` 会先编译并运行 `tests/RowMatcherTest.java`，测试失败时会终止构建。

编译使用的平台 `android.jar` 不包含 `java.lang.invoke.LambdaMetafactory`，因此源码使用匿名内部类，没有使用 lambda。

## 项目结构

```text
lsposed-module/
├── AndroidManifest.xml                # Xposed 模块元数据
├── assets/xposed_init                 # 模块入口
├── res/values/arrays.xml              # LSPosed 推荐作用域
├── src/main/java/win/liamhui/longscreenshot/
│   ├── ModuleEntry.java               # Hook Activity 和 system_server 音量键
│   ├── PreviewInjector.java           # 注入长截屏按钮
│   ├── CaptureController.java         # 截图会话控制
│   ├── ScreenCaptureApi.java          # 调用 IWindowManager.captureDisplay
│   ├── GestureInjector.java            # 调用 IInputManager.injectInputEvent
│   ├── FrameSignature / RowMatcher    # 行签名和偏移匹配
│   ├── FrameStitcher / CompositeBuffer # 图像拼接和内存管理
│   ├── NativePreview.java             # 更新原生预览，必要时回退到相册保存
│   ├── MediaStoreSaver.java           # MediaStore 保存
│   ├── CaptureControl.java            # 停止广播和截图窗口
│   ├── StopChannel.java               # 截图窗口握手和 Hook 状态
│   ├── GpuLimits.java                 # 检测 GPU 纹理尺寸上限
│   ├── Tasks.java                     # 将预览任务切回前台
│   ├── SystemUiFacade.java            # Activity、insets 和 Intent 反射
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

## 卸载

在 LSPosed 中停用模块并重启设备即可。模块不会修改系统文件。

## 许可

本项目采用 GPL-3.0-only 许可证。

- 许可证全文见 [`LICENSE`](LICENSE)。
- 版权和分发声明见 [`NOTICE`](NOTICE)。
- 源文件使用 `SPDX-License-Identifier: GPL-3.0-only` 标记。
- 构建时会将 `LICENSE` 和 `NOTICE` 一并打包到 APK 的 `assets/` 目录。

分发本项目时，请遵守 GPLv3 的源码提供和再分发要求。

## 作者

[liam-hyl](https://github.com/liam-hyl)
