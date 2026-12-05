# Native-LongScreenshot（LineageOS SystemUI 长截屏模块）

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

[English](README.md) · **中文**

在 LineageOS 的**原生截图预览界面**里，「编辑」按钮左侧注入一个同风格的
「长截屏」按钮。点击后自动滚动、连续截图、拼接，完成后回到**同一个原生预览界面**展示长图，可以继续
**裁剪 / 保存 / 分享 / 编辑**；保存相册。

> **前置条件**：在「设置 → 系统 → 按键」中开启**点击进行局部截图**。
> 不开启时截图会直接走自动保存流程，不会进入本模块 Hook 的全屏预览，因此看不到长截屏按钮。

```
截图 → 原生预览（保存/取消/分享/编辑） → 「长截屏」 → 自动滚动拼接 → 原生预览（长图） → 保存到 Pictures/Screenshots
```

本模块由 LSPosed 在运行时注入；无需 root 授权、无需 Shizuku、无需无障碍服务、
无需 MediaProjection（SystemUI 自身已持有 `INJECT_EVENTS` 与 `READ_FRAME_BUFFER` 权限）。

---

## 环境要求

| 项目 | 要求 |
|---|---|
| 设备 | 已验证 LineageOS 24.0（Android 17）；LineageOS 22/23（Android 15/16）为实验性支持，见下方「兼容性」 |
| 框架 | LSPosed（支持 legacy Xposed API 82），KernelSU 可，普通 Magisk 亦可 |

## 兼容性

模块适配的是 **LineageOS 的截图实现**，不是某个 Android 版本号：

| LineageOS | Android | 状态 |
|---|---|---|
| **24.x** | 17 | **已验证** |
| 22.x – 23.x | 15 – 16 | 实验性：预览流程相同（`screenshot.scroll.*`），截图接口走 `android.window.ScreenCapture` 回退，尚未真机验证 |
| 21.x 及更早 | ≤ 14 | 不支持：截图流程不同（悬浮 chip，而非全屏预览 Activity） |
| 基于 LineageOS 的 ROM（crDroid 及其它衍生版） | — | **未验证，请自行测试**：多数会继承同样的截图代码，但不做任何保证；请先看日志、确认按钮正常后再依赖它 |
| 非 LineageOS 的 ROM（AOSP/Pixel、MIUI、OneUI、ColorOS…） | — | 不支持（截图实现不同）；模块会安全失败（不注入、不崩溃、不影响原生截图） |

模块与 CPU 架构无关（纯 dex）。前提是目标 SystemUI 具备 `INJECT_EVENTS`、`READ_FRAME_BUFFER`、
`WRITE_SECURE_SETTINGS` 权限（AOSP 系 SystemUI 默认都有）。

## 安装

1. 安装 `Native-LongScreenshot-*.*.*.apk`。
   **从 2.x 升级：** 应用包名已改为 `win.liamhui.longscreenshot`，需要先卸载旧版；
   LSPosed 里会作为新模块出现，作用域要重新勾选。
2. 打开 **LSPosed 管理器 → 模块 → Native LongScreenshot**，启用模块。
3. 勾选作用域：模块已通过 `xposedscope` 声明**推荐作用域**，模块页会直接显示
   「系统界面 / System UI」（`com.android.systemui`）与「系统框架 / System Framework」（`android`），
   **两个都是必需的**：「系统框架」里的 Hook 负责音量键停止，开机后模块会校验它是否加载
   （没加载时点击长截屏会直接提示并中止，不会进入一个停不下来的截图）。
4. 重启（或至少 `killall com.android.systemui` 让 SystemUI 重启，LSPosed 会重新注入）。

### 验证是否生效

```bash
adb logcat -s LongSS
```

按下截图键后应出现类似日志：

```
I LongSS: load package=com.android.systemui process=com.android.systemui:screenshot sdk=37 ...
I LongSS: hook installed: com.android.systemui.screenshot.scroll.LongScreenshotActivity#onCreate
I LongSS: long-screenshot button injected (parent=androidx.constraintlayout.widget.ConstraintLayout, editId=...)
```

如果没有任何 `LongSS` 日志：模块未启用、作用域没勾选，或者没重启 SystemUI。

## 使用

1. 电源键 + 音量下键截图，出现原生预览（左上「保存/取消」、右下「编辑」铅笔）。
2. 点击「编辑」左侧新增的**双箭头图标**（长截屏）。
3. 预览界面退到后台，当前 App 自动向上滚动并逐屏截图；**此期间请不要触摸屏幕**。
   **想提前结束就按音量键**——音量键由 system_server 里的 Hook 直接消费（音量不变、无面板），
   已截取的部分会照常拼接展示。没有通知栏，也没有其它停止入口。
4. 结束后预览界面自动回到前台，并显示拼接好的长图：
   - 拖动上下手柄可裁剪；
   - 「保存」写入 `Pictures/Screenshots/Screenshot_<时间>_<应用名>.png`，相册立即可见；
   - 「分享 / 编辑 / 取消」与原生行为一致。

## 实现要点

| 环节 | 做法 | 依据 |
|---|---|---|
| 注入点 | Hook `com.android.systemui.screenshot.scroll.LongScreenshotActivity#onCreate`，把按钮作为 `R.id.edit` 的兄弟节点插入同一个 `ConstraintLayout` | 该 Activity 是唯一 inflate `res/layout/long_screenshot.xml` 的类（全 dex 仅一处引用该 layout id） |
| 按钮样式 | 复用 `edit` 的 `background`（`screenshot_edit_background`：16dp 圆角）、`imageTintList`、16dp padding、56dp 尺寸；图标用 SystemUI 自带的 `ic_screenshot_scroll` | 与参考截图逐像素比对：FAB 56dp、右下 16dp 边距、药丸按钮 48dp 高（背景内缩 4dp） |
| 截图 | 反射 `IWindowManager.captureDisplay(displayId, CaptureArgs, listener)`，类为 `android.window.ScreenCaptureInternal`（Android 17）或 `android.window.ScreenCapture`（Android 14–16） | 与 `ImageCaptureImpl.captureDisplay` 完全同构 |
| 滑动 | 反射 `IInputManager.injectInputEvent(MotionEvent, 0)` 注入完整 DOWN→MOVE*→停住→UP 手势 | SystemUI 已获授 `android.permission.INJECT_EVENTS`（`granted=true`） |
| 拼接 | 行签名匹配重叠区、只追加新出现的内容、RGB_565 增量拼接，并带 8 项 JVM 单测 | `RowMatcher` / `FrameStitcher` / `CompositeBuffer` + `tests/RowMatcherTest.java` |
| 拼接安全带 | 只从**屏幕中段（可用高度 55% 以上）**追加新内容：应用底栏/标签栏/悬浮按钮都在该线以下，永远不会被重复拼进长图；该线以下的剩余内容在最后从最后一帧取一次 | 纯像素拼接的常见做法，避免底栏重复 |
| 结果预览 | 复用 `ScrollCaptureController$BitmapScreenshot` 实例，替换其 `mBitmap/mBitmapDrawable` 后放回 `LongScreenshotData`；或直接把新图的 Drawable 换进 `mPreview` | 该内部类字段 public、dex 中无构造器，SystemUI 自身用它显示单页截图 |
| 保存 | 完全走原生 `ImageExporter` → MediaStore `Pictures/Screenshots`，文件名带应用名 | `ImageExporter.SCREENSHOTS_PATH` |

## 已知限制

- **从当前视口向下截取**：不会自动回到页面顶部（避免在已到顶的页面上误触发下拉刷新）。需要整页时请先手动滚到顶部。
- 单张长图的高度上限来自 **GPU 图层上限**而不是堆：SystemUI 导出时用
  `HardwareRenderer.createHardwareBitmap` 把预览渲染成位图，图层高度超过 GPU 最大纹理尺寸时会得到
  **全黑**的 PNG。模块**每个 `:screenshot` 进程只探测一次** `GL_MAX_TEXTURE_SIZE`
  （在采集线程上创建一次性 EGL 上下文，结果缓存在内存里；日志
  `GPU GL_MAX_TEXTURE_SIZE=… -> max stitched height=…`），保留 512 px 余量；探测失败则回退
  16 000 px——16k 上限的 GPU 上实际约 15 900 px（≈6 屏）。超过上限的部分会被截断并正常出图。
- 只处理纵向滚动页面；横向滚动、`ViewPager` 翻页类界面不支持。
- `FLAG_SECURE` 界面（银行、密码框）截出来是黑屏，会提示「画面为空」并恢复原预览。
- 页面有持续动画（视频、GIF、滚动字幕）时，重叠匹配可能失准，建议在静态页面使用。
- 依赖 SystemUI 私有类名/字段名；ROM 大版本升级后若改名，模块会**放弃注入而不是崩溃**（日志会写明原因）。

## 常见问题

| 现象 | 处理 |
|---|---|
| 点击后提示需要「系统框架」作用域 | 在 LSPosed 勾选「系统框架」（`android`）并重启——system_server 的 Hook 只在开机注入。模块没检测到它时会拒绝开始，避免出现停不下来的截图 |
| 模块页看不到「推荐作用域」 | 确认装的是 1.0.1+（manifest 内含 `xposedscope`）；部分 LSPosed 版本不显示推荐项时手动勾选「系统界面 / com.android.systemui」与「系统框架 / android」即可 |
| 预览里没有长截屏按钮 | 先确认已开启「设置 → 系统 → 按键 → **点击进行局部截图**」，且截图确实进入了全屏预览。再检查 `adb logcat -s LongSS`：无日志 → 作用域/重启问题；有 `edit button not found` → ROM 改了布局，见 `docs/ANALYSIS.md` |
| 点击后没有滚动 | App 可能本来就不可滚动（会提示）；或界面处于 `FLAG_SECURE` |
| 滚动后提示「长截屏失败」 | 1.0.4 起改为「预览退后台 → 截图 → 任务拉回前台原地替换图片」；若拉不回来则**直接存相册**（不再重新拉起 Activity，该路径会让 `:screenshot` 进程退出，表现为闪一下且无图）。排查看 `adb logcat -s LongSS` 的 `task-front methods:`、`preview brought back in place`、`bestOffset/bestMismatch` |
| 拼接出现重复/缺行 | 页面含动态内容；把 `CaptureConfig.settleMs` 调大、`swipeDistance` 调小后重新构建 |
| 保存失败 | 查看 `LongSS` 日志；失败时会自动降级为直接写 MediaStore，若仍失败会 Toast 提示 |
| 想看详细过程 | `adb logcat -s LongSS`，每个帧都有 `frame N offset=... appendedRows=...` |

## 构建

```bash
# 1. 准备工具链（首次约 800 MB；已存在时会自动复用）
bash tools/bootstrap.sh
#    或复用其它项目已下载好的工具链：
#    LONGS_SCREENSHOT_TOOLCHAIN=/path/to/other/.toolchain bash tools/bootstrap.sh

# 2. 构建 + 运行 JVM 单测 + 签名
bash tools/build.sh
# 产物：dist/Native-LongScreenshot-3.0.0.apk
```

构建链为 `aapt2 link → javac(Java 8) → d8(min-api 30) → zipalign → apksigner`，不需要 Gradle / Android Studio。
`tools/build.sh` 会先编译并运行 `tests/RowMatcherTest.java`（纯 JVM 的偏移匹配单测），失败即中止。

> 注意：`android.jar` 不含 `LambdaMetafactory`，模块源码不使用 lambda，新增代码请用匿名内部类。

## 目录结构

```
lsposed-module/
├── AndroidManifest.xml                # xposedmodule 元数据 + assets/xposed_init
├── assets/xposed_init                 # win.liamhui.longscreenshot.ModuleEntry
├── res/values/arrays.xml              # xposedscope：推荐作用域 com.android.systemui + android
├── src/main/java/win/liamhui/longscreenshot/
│   ├── ModuleEntry.java               # IXposedHookLoadPackage；Hook Activity 与 system_server 音量键
│   ├── PreviewInjector.java           # 注入「长截屏」按钮（同风格、ConstraintLayout 约束）
│   ├── CaptureController.java         # 会话编排：预览退后台→稳定首帧→循环滑动/截图/拼接→回预览
│   ├── ScreenCaptureApi.java          # 反射 IWindowManager.captureDisplay
│   ├── GestureInjector.java           # 反射 IInputManager.injectInputEvent
│   ├── FrameSignature / RowMatcher    # 纯 Java 行签名与偏移匹配（含单测）
│   ├── FrameStitcher / CompositeBuffer # 拼接与内存上限
│   ├── NativePreview.java             # 原地复用预览 / 存相册兜底
│   ├── MediaStoreSaver.java           # 降级直接存相册
│   ├── CaptureControl.java            # 停止广播接收 + 采集窗口（无通知）
│   ├── StopChannel.java               # 接管窗口握手 + system_server Hook 存活标记
│   ├── GpuLimits.java                 # 探测 GL_MAX_TEXTURE_SIZE 决定导出高度上限
│   ├── Tasks.java                     # 把预览任务拉回前台
│   ├── SystemUiFacade.java            # Activity 字段/Insets/Intent 反射封装
│   ├── Reflect.java / ModuleLog.java / Ui.java / CaptureConfig.java / Bitmaps.java / FrameReader.java
├── tests/RowMatcherTest.java
├── tools/bootstrap.sh
├── tools/build.sh
└── docs/ANALYSIS.md                   # 反编译证据与 Hook 依据
```

## 卸载

LSPosed 管理器中停用模块并重启即可恢复原生行为；模块本体不修改任何系统文件。

## 许可证

本项目（源码、构建脚本、文档与 APK）**全部以 GNU General Public License v3.0 发布**：

- 许可证全文见 [`LICENSE`](LICENSE)，版权与分发声明见 [`NOTICE`](NOTICE)；
- 每个源文件首行带 `SPDX-License-Identifier: GPL-3.0-only`；
- 构建产物中的 `assets/LICENSE`、`assets/NOTICE` 随 APK 一起分发。

GPLv3 的主要义务：分发二进制时须同时提供对应源码；修改后再分发须同样使用 GPLv3；
不得附加额外限制。本项目为独立实现，不含第三方代码。

## 作者

[liam-hyl](https://github.com/liam-hyl)
