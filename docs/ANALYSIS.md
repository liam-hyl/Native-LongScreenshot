# 反编译分析与 Hook 依据

本文记录模块设计所依据的**实测证据**。所有结论都来自设备上实际运行的 `SystemUI.apk`（以及
`framework-res.apk`、`services.jar`、`dumpsys package` 输出），不是对 AOSP 的推测。

> 复现步骤见文末 §10。文中出现的 `out/...` 路径是分析时生成的临时目录，不随源码交付。

---

## 1. 设备与镜像

| 项 | 值 | 来源 |
|---|---|---|
| 机型 | POCO F6（peridot） | `device-getprop.txt` |
| ROM | `ro.lineage.version = 24.0-20261127-NIGHTLY-peridot` | 同上 |
| Android | `ro.build.version.release = 17`，`sdk = 37` | 同上 |
| 密度 | `ro.sf.lcd_density = 480` → 3.0 px/dp | 同上 |
| 分辨率 | 1220 × 2712 | 参考截图 |
| 堆上限 | `dalvik.vm.heapsize = 512m`，`heapgrowthlimit = 256m`（SystemUI 未声明 largeHeap） | 同上 |

SystemUI 包信息（`systemui-package.txt`）：

```
Package [com.android.systemui]
  appId=10100   sharedUser=SharedUserSetting{ android.uid.systemui/10100 }
  codePath=/system_ext/priv-app/SystemUI
  versionName=17  minSdk=37  targetSdk=37
  hiddenApiEnforcementPolicy=0
  usesNonSdkApi=true
```

`hiddenApiEnforcementPolicy=0`（关闭隐藏 API 限制）与 `usesNonSdkApi=true` 是本方案可以
在进程内直接反射系统私有 API 的前提。

---

## 2. 结论一：截图预览界面是 `LongScreenshotActivity`

### 2.1 布局与控件

`SystemUI.apk` 的 `res/layout/long_screenshot.xml` 就是一个 `ConstraintLayout`，包含：

```xml
<Button  android:id="@id/save"   android:layout_height="48.0dip" android:layout_marginStart="8.0dip"
         android:background="@drawable/overlay_button_background" .../>
<Button  android:id="@id/cancel" android:layout_height="48.0dip" android:layout_marginStart="6.0dip"
         android:background="@drawable/overlay_button_outline" .../>
<ImageButton android:id="@id/share" layout_width/height="48.0dip" ... 右上角 />
<ImageView android:id="@id/preview" paddingHorizontal="48.0dip" paddingBottom="42.0dip" .../>
<com.android.systemui.screenshot.scroll.CropView       android:id="@id/crop_view" .../>
<com.android.systemui.screenshot.scroll.MagnifierView  android:id="@id/magnifier" .../>
<ImageButton android:id="@id/edit" layout_width/height="56.0dip"
             layout_marginBottom="16.0dip" layout_marginEnd="16.0dip"
             background="@drawable/screenshot_edit_background"
             src="@drawable/ic_screenshot_edit"
             tint="@color/materialColorOnSecondaryFixed" .../>
```

- `overlay_button_background` 是 `inset(top=4dp,bottom=4dp)` 包着的 40dp 高、20dp 圆角的 shape，
  因此 48dp 的按钮**可见药丸只有 40dp 高**。
- `screenshot_edit_background` 是 16dp 圆角矩形，填充 `materialColorSecondaryFixedDim`。

### 2.2 与参考截图 `Screenshot.png` 的像素比对（1220×2712，密度 3.0）

| 测量项 | 实测 | 布局声明 | 结论 |
|---|---|---|---|
| 保存药丸可见高度 | y=139..258 → 119px ≈ 40dp | 48dp − 2×4dp 内缩 = 40dp | 一致 |
| 保存左边界 | x=24 → 8dp | `marginStart=8dp` | 一致 |
| 保存/取消间距 | 19px ≈ 6dp | `marginStart=6dp` | 一致 |
| 编辑 FAB 尺寸 | 168×168px = 56×56dp | 56dp | 一致 |
| 编辑 FAB 边距 | 右/下各 48px = 16dp | `marginEnd/Bottom=16dp` | 一致 |
| 全屏底色 | `#EEEEEE` | `Theme.LongScreenshotActivity` 的 `colorBackground=@color/materialColorSurfaceContainer`（= `@android:color/system_surface_container_light`） | 一致 |
| 预览区左右留白 | 约 144px ≈ 48dp | `preview paddingHorizontal=48dp` | 一致 |

参考截图中间的裁剪手柄、上下/左右中点圆点，正是 `CropView` 的裁剪手柄；AOSP 的截图浮窗
（`res/layout/screenshot_shelf.xml`，底部一排操作芯片、无保存/取消、无裁剪）与截图完全不同。

### 2.3 唯一引用者

APK 的 3 个 dex 中，`0x7f0d016c`（`layout/long_screenshot`）**只被一个类引用**：

```
smali_classes2/com/android/systemui/screenshot/scroll/LongScreenshotActivity.smali:248
    const v0, 0x7f0d016c
```

`AndroidManifest.xml:272`：

```xml
<activity android:exported="false" android:finishOnTaskLaunch="true"
          android:label="@string/screenshot_scroll_label"
          android:name="com.android.systemui.screenshot.scroll.LongScreenshotActivity"
          android:process=":screenshot" android:theme="@style/LongScreenshotActivity"/>
```

### 2.4 关键字段与方法（`LongScreenshotActivity.java`，行号为反编译文件行号）

| 位置 | 内容 |
|---|---|
| L147-210 `onCreate` | `setContentView(R.layout.long_screenshot)`；`mPreview/mSave/mEdit/mShare/mCancel/mCropView/mMagnifierView` 均通过 `requireViewById` 获取并注册点击监听 |
| L99-118 | 点击分发：`R.id.edit` → `startExport(PendingAction.EDIT)`；`R.id.save` → `startExport(SAVE)`；`cancel` → `finishAndRemoveTask()` |
| L221-294 `onStart` | `mLongScreenshotHolder.mLongScreenshot.getAndSet(null)`，然后设置 `mPreview` 的 `Drawable`、`MagnifierView`、裁剪手柄可见；并把长图写入 cache |
| L330-371 `startExport` | 用 `mPreview.getDrawable()` + `CropView.getCropBoundaries()` 渲染 → `ImageExporter.Task` → MediaStore |
| L373-440 `updateImageDimensions` | 根据 `Drawable` 固有尺寸与 `mPreview` 尺寸计算裁剪区域 |

所有相关字段都是 **public**：

```
.field public mLongScreenshot:...ScrollCaptureController$LongScreenshot;
.field public mLongScreenshotHolder:...LongScreenshotData;
.field public mActionIntentCreator:...ActionIntentCreator;
.field public mPreview:Landroid/widget/ImageView;
.field public mEdit:Landroid/view/View;
```

`R.id.edit = 0x7f0a0304`。

---

## 3. 结论二：预览是系统**直接**拉起的（因此按钮一定可见）

`com.android.systemui.screenshot.ScreenshotController#handleScreenshot` 的反编译显示：

```
iget v5, ScreenshotData->type:I
...
if (type == 2) {                                  // 全屏截图路径
    Bitmap bmp = imageCapture.captureDisplay(displayId, null);   // 重新截屏
    BitmapScreenshot bs = new BitmapScreenshot();                // 复用对象
    bs.mBitmap = bmp;
    bs.mBitmapDrawable = new BitmapDrawable(res, bmp);
    executeBatchScrollCapture$2(0) {                             // 把 bs 放进 LongScreenshotData
        longScreenshotHolder.mLongScreenshot.set(bs);
        longScreenshotHolder.mNeedsMagnification = false;
        onCaptureComplete.run();                                 // -> handleScreenshot$4$1(2)
    }
    return;                                                      // 不走截图浮窗、不自动保存
}
```

`handleScreenshot$4$1(2)` 的执行体：

```java
Intent intent = actionIntentCreator.createLongScreenshotIntent(userHandle, Uri.EMPTY);
options.setLaunchDisplayId(...); 
windowContext.startActivity(intent, options.toBundle());
statusBarManager.collapsePanels();
```

也就是说：**按下截图键后，全屏截图会直接进入这个长截图预览 Activity，且需要用户点「保存」**——这正好
解释了参考截图里为什么是「保存 / 取消 / 分享 / 编辑」而不是 AOSP 14/15 的自动保存浮窗。

`createLongScreenshotIntent`（`ActionIntentCreator`）：

```
Intent(context, LongScreenshotActivity.class)
  .putExtra("screenshot-userhandle", user)
  .putExtra("original-screenshot", uri)
  .addFlags(NEW_TASK | MULTIPLE_TASK | NO_ANIMATION)
```

---

## 4. 结论三：结果预览可以零成本复用

`ScrollCaptureController$BitmapScreenshot` 是 `final` 内部类、extends `LongScreenshot`，
**dex 中没有构造器**（SystemUI 自己也是 `new-instance` 后直接调用父类 `<init>`），字段全部 public：

```
.field public mBitmap:Landroid/graphics/Bitmap;
.field public mBitmapDrawable:Landroid/graphics/drawable/BitmapDrawable;
.field public mLongScreenshot:Ljava/util/concurrent/atomic/AtomicReference;   // 在 LongScreenshotData 中
```

它重写了 `getWidth/getHeight/getTop/getBottom/getPageHeight/getDrawable/toBitmap/release`
（全部直接读写 `mBitmap`，`release()` 空实现，不触碰 `ImageTileSet`）。

因此模块的做法是：截图时只把预览 Activity **退到后台**（`moveTaskToBack`），完成后用
`moveTaskToFront`（本机为 5 参 `(IApplicationThread, String, int, int, Bundle)`）或
`FLAG_ACTIVITY_REORDER_TO_FRONT` 把它拉回前台，直接替换 `mPreview` 的 Drawable，并同步
`BitmapScreenshot` 的 `mBitmap/mBitmapDrawable` 与裁剪层（`updateImageDimensions()`）。
只有该 Activity 已被系统回收时，才把包装对象放回 `LongScreenshotData.mLongScreenshot` 并用
`createLongScreenshotIntent` 拉起一个新实例；两条路都失败则直接写相册，避免丢图。

`LongScreenshotData`（`:screenshot` 进程内的 DI 单例）字段：

```
.field public mForegroundAppName:Ljava/lang/String;
.field public mNeedsMagnification:Z
.field public final mLongScreenshot:Ljava/util/concurrent/atomic/AtomicReference;
.field public final mTransitionDestinationCallback:Ljava/util/concurrent/atomic/AtomicReference;
```

`onStart` 会 `getAndSet(null)` 取走它并渲染，所以只要在 `startActivity` 之前写入即可。
`mForegroundAppName` 已由 `ScreenshotController` 在截图时写好，用作保存文件名的应用名。

---

## 5. 结论四：截图与滑动都不需要额外权限

### 5.1 权限（`systemui-package.txt`）

| 权限 | 状态 |
|---|---|
| `android.permission.INJECT_EVENTS` | 请求 + `granted=true` |
| `android.permission.READ_FRAME_BUFFER` | 请求 + `granted=true` |
| `android.permission.MANAGE_MEDIA_PROJECTION` / `WRITE_MEDIA_STORAGE` / `MANAGE_EXTERNAL_STORAGE` | `granted=true` |

### 5.2 截图 API（`ImageCaptureImpl.captureDisplay`）

```java
ScreenCaptureInternal.CaptureArgs args =
        new ScreenCaptureInternal.CaptureArgs.Builder().setSourceCrop(rect).build();
ScreenCaptureInternal.ScreenCaptureListener listener =
        ScreenCaptureInternal.createSyncCaptureListener();
windowManager.captureDisplay(displayId, args, listener);   // IWindowManager
return listener.getBuffer().asBitmap();                     // ScreenshotHardwareBuffer
```

`asBitmap()` 返回的是 **hardware bitmap**（`Bitmap.getConfig()==HARDWARE`），
`getPixels()` 会抛异常，所以模块每帧先 `copy(ARGB_8888)` 成软件位图再做匹配/拼图。

### 5.3 手势 API

`IInputManager`（`android.hardware.input.IInputManager$Stub.asInterface(ServiceManager.getService("input"))`）
的 `injectInputEvent(MotionEvent, int)`。`INJECT_EVENTS` 已授予，`mode=0`（ASYNC）。
必须发送完整手势（DOWN → 多个 MOVE → UP），只发一个 MOVE 不会触发正常的滚动物理。

---

## 6. 结论五：保存路径

`ImageExporter`：

```
SCREENSHOTS_PATH = Pictures/Screenshots
createFilename(now, format, 0, appLabel) = "Screenshot_%1$tY%<tm%<td-%<tH%<tM%<tS_%2$s.%3$s"
```

`LongScreenshotActivity.startExport(SAVE)` 直接调用它，因此我们的长图会以
`Screenshot_<时间>_<应用名>.png` 落到相册，`IS_PENDING` / `date_added` 等元数据与原生完全一致。

---

## 7. Hook 设计

| 项 | 值 |
|---|---|
| 目标包 | `com.android.systemui`（LSPosed 作用域：System UI） |
| 目标进程 | `com.android.systemui:screenshot`（Activity 的 `android:process`），模块在其它进程只打日志 |
| Hook 点 | `com.android.systemui.screenshot.scroll.LongScreenshotActivity#onCreate(Bundle)`，`afterHookedMethod` |
| 为什么不 hook `onStart` | `onStart` 依赖 `LongScreenshotData` 已被填充，且首次进入与重建都会走；`onCreate` 更早、稳定、每次重建都会执行 |
| 幂等 | 新按钮带 `View.setTag("LongSS.button")`，父容器已有则跳过 |
| 失败保护 | 所有 hook 回调 `try/catch(Throwable)`，只写日志，绝不影响原生截图 |

### 备用注入点（若将来 ROM 改回截图浮窗）

本机 `ScreenshotController.handleScreenshot` 中非 `type==2` 的分支仍然会显示浮窗式预览
（`ScreenshotShelfView` + `screenshot_shelf.xml`，操作按钮由
`ScreenshotActionsController$ActionsCallback#provideActionButton(ActionButtonAppearance, Function0)`
以数据驱动方式添加）。若目标 ROM 使用该路径，只需把 injector 换成：

```java
XposedBridge.hookAllMethods(ScreenshotActionsController$ActionsCallback.class,
        "provideActionButton", after -> 复用原始参数追加一个我们的 ActionButtonViewModel)
```

拼接/预览/保存逻辑不变。

---

## 8. 关键反射点清单

| 用途 | 反射对象 |
|---|---|
| 预览状态 | `LongScreenshotActivity.mLongScreenshot / mLongScreenshotHolder / mActionIntentCreator / mScreenshotUserHandle` |
| 结果回填 | `LongScreenshotData.mLongScreenshot`（`AtomicReference`）、`BitmapScreenshot.mBitmap / mBitmapDrawable` |
| 再次预览 | `ActionIntentCreator.createLongScreenshotIntent(UserHandle, Uri)` |
| 截图 | `android.window.ScreenCaptureInternal`、`...$CaptureArgs$Builder`、`...$ScreenCaptureListener`、`WindowManagerGlobal.getWindowManagerService().captureDisplay(int, CaptureArgs, ScreenCaptureListener)` |
| 滑动 | `android.hardware.input.IInputManager$Stub.asInterface` → `injectInputEvent(MotionEvent, int)` |
| 按钮定位 | `R.id.edit` (= `0x7f0a0304`)，通过 `Resources.getIdentifier("edit","id","com.android.systemui")` 解析 |
| 按钮图标 | `drawable/ic_screenshot_scroll`（系统自带双箭头图标） |

---

## 9. 复现分析

```bash
cd /path/to/longscreenshot

# 1. dex 反编译（需要 JDK）
jadx --no-res -d out/jadx SystemUI.apk

# 2. 资源 + smali（需要 framework-res.apk 作为 framework）
java -jar apktool.jar if framework-res.apk -p out/fw
java -jar apktool.jar d -p out/fw -o out/apktool SystemUI.apk

# 3. 关键检索
grep -rn "0x7f0d016c" out/apktool/smali*        # 谁 inflate 了 long_screenshot 布局
grep -n "name=\"edit\"" out/apktool/res/values/public.xml
cat out/apktool/res/layout/long_screenshot.xml
sed -n '1,200p' out/jadx/.../screenshot/scroll/LongScreenshotActivity.java
sed -n '1,180p' out/jadx/.../screenshot/ImageCaptureImpl.java

# 4. 权限确认
adb shell dumpsys package com.android.systemui | grep -A2 INJECT_EVENTS
```
