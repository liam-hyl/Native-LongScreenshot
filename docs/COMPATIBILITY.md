# 兼容性调查

调查日期：2026-12-07。调查对象：Native LongScreenshot 3.0.0 对 SystemUI 的依赖。

调查结果：模块 hook 的类、字段和框架 API 都来自 AOSP，但普通截图打开预览界面依靠 LineageOS 的局部截图补丁。ROM 是否带这个补丁决定模块能否使用。

## 依赖

### AOSP 上游

以下依赖在 AOSP 17（`android-17.0.0_r2`）中存在：

| 依赖 | 用途 | 位置 |
|---|---|---|
| `screenshot.scroll.LongScreenshotActivity`（`onCreate` / `onStart`） | Hook 点、按钮宿主 | `packages/SystemUI/src/com/android/systemui/screenshot/scroll/LongScreenshotActivity.java` |
| `R.id.edit`、`R.id.preview`、`R.id.crop_view`、`R.id.magnifier` | 按钮定位、预览替换 | 同上 |
| `mPreview`、`mEdit`、`mCropView`、`mMagnifierView`、`mLongScreenshot` | 预览读写 | 同上 |
| `mLongScreenshotHolder`、`LongScreenshotData.mLongScreenshot`、`mScreenshotUserHandle` | 结果回填、用户 | `scroll/LongScreenshotData.java` |
| `android.window.ScreenCaptureInternal`（`CaptureArgs.Builder`、`createSyncCaptureListener`、`getBuffer().asBitmap()`） | 截屏 | `core/java/android/window/ScreenCaptureInternal.java` |
| `IWindowManager.captureDisplay(int, CaptureArgs, ScreenCaptureListener)` | 截屏调用 | `core/java/android/view/IWindowManager.aidl` |
| `IInputManager.injectInputEvent(InputEvent, int)` | 注入滑动 | `core/java/android/hardware/input/IInputManager.aidl` |
| `PhoneWindowManager.interceptKeyBeforeQueueing(KeyEvent, int)`、`systemReady()` | 音量键停止 | `services/core/java/com/android/server/policy/PhoneWindowManager.java` |
| `IActivityTaskManager.moveTaskToFront`（5 参） | 预览回前台 | `core/java/android/app/IActivityTaskManager.aidl` |

`ScreenCaptureInternal` 从 AOSP 17 开始存在；AOSP 16 及更早使用 `android.window.ScreenCapture`。

Android 14 的类在 `com.android.systemui.screenshot`，Android 15 起移到 `.scroll` 子包：

```text
android14-release  packages/SystemUI/src/com/android/systemui/screenshot/LongScreenshotActivity.java
android15-release  packages/SystemUI/src/com/android/systemui/screenshot/scroll/LongScreenshotActivity.java
```

### LineageOS 独有

| 依赖 | 用途 | 位置 |
|---|---|---|
| `ScrollCaptureController$BitmapScreenshot`（`mBitmap` / `mBitmapDrawable`） | 预览复用、裁剪尺寸 | `scroll/ScrollCaptureController.java` 第 157 行 |
| `WindowManager.TAKE_SCREENSHOT_SELECTED_REGION`（值为 2） | 局部截图请求类型 | LineageOS 新增；AOSP 只有 `TAKE_SCREENSHOT_FULLSCREEN` = 1 和 `TAKE_SCREENSHOT_PROVIDED_IMAGE` = 3 |
| `ScreenshotController` 局部截图分支 → `startPartialScreenshotActivity()` → `executeBatchScrollCapture(BitmapScreenshot)` | 按钮出现的唯一入口 | `ScreenshotController.kt` 第 178–185 行、第 413–429 行 |
| `LongScreenshotData.mForegroundAppName`、`mNeedsMagnification` | 文件名、放大镜 | `scroll/LongScreenshotData.java` |
| `LineageSettings.System.CLICK_PARTIAL_SCREENSHOT`（`click_partial_screenshot`）及 LineageParts 开关 | 决定截图请求类型 | LineageParts `ButtonSettings.java` 第 96 行；`LineageSettings.java` 第 2117 行 |

来源提交：

```text
82fe758736a82405bdf8b9caf893c28438101215   2022-06-23
SystemUI: screenshot: open long screenshot activity for partial screenshots
```

`ActionIntentCreator.createLongScreenshotIntent(UserHandle, Uri)` 和 `EXTRA_ORIGINAL_SCREENSHOT_URI` 在 AOSP 17 中已存在，模块没有使用。

## 截图流程

AOSP 17（`ScreenshotController.kt`）：

```text
截图 → 浮窗 chip → 点击「滚动截屏」箭头 → ScrollCaptureExecutor 自动滚动截屏
     → 完成后 startActivity(LongScreenshotActivity)
```

普通截图不打开该 Activity，模块没有注入点。

LineageOS 24（开启 `click_partial_screenshot` 时）：

```text
截图请求 type = TAKE_SCREENSHOT_SELECTED_REGION(2) → startPartialScreenshotActivity()
  → captureDisplay() 截一张 → 包装为 BitmapScreenshot → 写入 LongScreenshotData
  → startActivity(LongScreenshotActivity)
```

## 源码核查

核查方法：取仓库最新开发分支，检查 `packages/SystemUI/src/com/android/systemui/screenshot/scroll/ScrollCaptureController.java` 是否包含 `class BitmapScreenshot`，以及 `ScreenshotController.kt` 是否包含 `startPartialScreenshotActivity`。

包含补丁：

| ROM | 分支 |
|---|---|
| LineageOS | lineage-24.0 |
| crDroid | 17.0 |
| Evolution X | cnb、bka |
| PixelOS | seventeen |
| RisingOS Revived | sixteen |
| DerpFest | 17、16.2、15 |
| AICP | w16.2、v15.0 |
| BlissRoms | xylobium |
| LMODroid | fifteen-qpr2 |
| 其它 | The Clover Project 17、Lunaris-AOSP 16.2、CaesiumOS、GenesisOS、SunOS 16.2、HaloUI、ResurrectedRemixOS rr-17.0、Yasvara yasvara-17.0、CharaROM、AstralOS、BataviaOS 17.0、Edith-AOSP 17.0、Project-PenguinOS、Project-NexOS |

分支与发行版版本不是一回事：crDroid 13.x 对应分支 17.0；Evolution X 12.x 对应 cnb；PixelOS 17.0、DerpFest 17.0、BlissRoms 20.2 与分支同名。RisingOS Revived 和 AICP 只在 Android 16 分支上核查过，没有验证 Android 17 的源码。

开关位置：crDroid 在 crDroid Settings → Buttons；Evolution X 和 RisingOS 自带 LineageParts；DerpFest 在 DerpFestParts 和 DerpFestSettings。PixelOS 的 Settings 里没找到开关，见「尚未验证」。LMODroid 的 A16 分支已经没有该补丁。

GitHub 代码搜索显示，默认分支中包含 `BitmapScreenshot` 的系统源码仓库约 135 个，多数是 LineageOS 衍生仓库或从 LineageOS 拣选了该补丁。

不包含补丁：

| ROM | 分支 |
|---|---|
| YAAP | seventeen |
| AOSPA | calcite、main |
| CalyxOS | android17 |
| GrapheneOS | 17-qpr2 |
| LMODroid | android16-qpr2-release |
| Neoteric-OS | cnb |
| ArcvelleOS | vertex |
| CipherOS | seventeen |
| Pixel 官方、原生 AOSP | 17 |

CalyxOS 有 lineage-sdk 和 CalyxParts，但框架没有局部截图路由。

路径已变化、未计入统计的仓库：PixelBuilds、DumberOS、Project-Mist-OS、CYCLONE、Zendroid、IgnisOS、ProjectEverest。`/e/OS` 和 `iodéOS` 使用自建 GitLab，未验证。

## 缺少补丁时的行为

1. 普通截图只显示 AOSP 浮窗 chip，`LongScreenshotActivity` 不启动，模块不注入。
2. 使用 AOSP 自带的滚动截屏后，Activity 启动，按钮出现。此时界面是预览本身，无法滚动，点击按钮通常提示「当前页面不支持滚动」。即使完成截图，`mLongScreenshot` 也不是 `BitmapScreenshot`，`NativePreview.prepareWrapper()` 无法替换字段，只能替换 `mPreview` 的 drawable，裁剪和放大镜使用的原始尺寸可能不匹配。
3. 模块不会崩溃，也不会破坏原生截图。失败路径写入日志，并尽量将图片保存到相册。

## 自查

设置中是否有「点击进行局部截图」：

| ROM | 位置 |
|---|---|
| LineageOS | 设置 → 系统 → 按键 |
| crDroid | crDroid 设置 → 按键 |
| Evolution X / RisingOS | 系统 → 按键（LineageParts） |
| DerpFest | DerpFest 设置 → 按键 |

也可以直接检查 APK：

```bash
adb pull /system_ext/priv-app/SystemUI/SystemUI.apk   # 旧版 ROM 可能在 /system/priv-app/SystemUI/
unzip -p SystemUI.apk 'classes*.dex' | grep -a -c BitmapScreenshot
# 大于等于 1：包含补丁；0：不包含
```

封装脚本：

```bash
bash tools/check-rom.sh
```

## 尚未验证

- `click_partial_screenshot` 默认关闭（`getIntForUser(..., 0, ...)`）。只带框架补丁、没有开关界面的 ROM（例如 PixelOS）没有点击入口。理论上可以通过 `content://lineagesettings/system` 写入，未验证。
- 补丁可能随上游合并丢失，LMODroid A16 属于这种情况。
- 以上结论全部来自源码静态检查，除 LineageOS 24 外没有真机运行记录。

## 复现

```bash
# AOSP 17 包含 LongScreenshotActivity 和 ScreenCaptureInternal
curl -s 'https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-17.0.0_r2/packages/SystemUI/src/com/android/systemui/screenshot/scroll/LongScreenshotActivity.java?format=TEXT' | base64 -d | head
curl -s 'https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-17.0.0_r2/core/java/android/window/ScreenCaptureInternal.java?format=TEXT' | base64 -d | head

# AOSP 17 不包含局部截图
curl -s 'https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-17.0.0_r2/packages/SystemUI/src/com/android/systemui/screenshot/ScreenshotController.kt?format=TEXT' | base64 -d | grep -c TAKE_SCREENSHOT_SELECTED_REGION   # 0
curl -s 'https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-17.0.0_r2/core/java/android/view/WindowManager.java?format=TEXT' | base64 -d | grep -n 'TAKE_SCREENSHOT_'   # 只有 1 和 3

# LineageOS 24 包含补丁
curl -s 'https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-24.0/packages/SystemUI/src/com/android/systemui/screenshot/scroll/ScrollCaptureController.java' | grep -n 'class BitmapScreenshot'
```

替换仓库和分支即可复现上表中的任意一项。
