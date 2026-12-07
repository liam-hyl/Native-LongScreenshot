#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
#
# Checks whether a ROM's SystemUI.apk carries what Native LongScreenshot needs:
#
#   1. com.android.systemui.screenshot.scroll.LongScreenshotActivity  (Android 15+)
#   2. ScrollCaptureController$BitmapScreenshot                       (LineageOS patch)
#
# Usage:
#   bash tools/check-rom.sh                 # pulls SystemUI.apk from the connected device
#   bash tools/check-rom.sh SystemUI.apk    # checks a local APK
set -uo pipefail

APK="${1:-}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

if [ -z "$APK" ]; then
  command -v adb >/dev/null 2>&1 || { echo "adb not found; pass a SystemUI.apk path instead" >&2; exit 2; }
  for path in \
    /system_ext/priv-app/SystemUI/SystemUI.apk \
    /system/priv-app/SystemUI/SystemUI.apk \
    /product/priv-app/SystemUI/SystemUI.apk; do
    if adb shell "[ -f $path ]" >/dev/null 2>&1; then
      echo "==> pulling $path"
      if adb pull "$path" "$TMP/SystemUI.apk" >/dev/null 2>&1; then
        APK="$TMP/SystemUI.apk"
        break
      fi
    fi
  done
  if [ -z "$APK" ]; then
    echo "could not pull SystemUI.apk; pass the APK path as the first argument" >&2
    exit 2
  fi
  echo "==> device: $(adb shell getprop ro.lineage.version 2>/dev/null | tr -d '\r' || true)"
  echo "==> Android $(adb shell getprop ro.build.version.release 2>/dev/null | tr -d '\r' || true)"
fi

[ -f "$APK" ] || { echo "no such file: $APK" >&2; exit 2; }

echo "==> reading dex strings from $APK"
unzip -p "$APK" 'classes*.dex' > "$TMP/dex.bin" 2>/dev/null || {
  echo "cannot read classes*.dex from the APK" >&2
  exit 2
}

has() {
  if LC_ALL=C grep -a -q -F "$1" "$TMP/dex.bin"; then echo "YES"; else echo "NO"; fi
}

SCROLL_PACKAGE="$(has 'screenshot/scroll/LongScreenshotActivity')"
BITMAP_SCREENSHOT="$(has 'BitmapScreenshot')"
FOREGROUND_APP="$(has 'mForegroundAppName')"

echo
printf '  %-58s %s\n' "Android 15+ scroll package (screenshot/scroll)" "$SCROLL_PACKAGE"
printf '  %-58s %s\n' "LineageOS partial-screenshot patch (BitmapScreenshot)" "$BITMAP_SCREENSHOT"
printf '  %-58s %s\n' "LineageOS preview label (mForegroundAppName)" "$FOREGROUND_APP"
echo

if [ "$SCROLL_PACKAGE" = "YES" ] && [ "$BITMAP_SCREENSHOT" = "YES" ]; then
  echo "RESULT: compatible."
  echo "        Enable 'Click to partial screenshot' (Settings -> System -> Buttons),"
  echo "        then take a screenshot: the preview should open with a double-chevron button."
elif [ "$SCROLL_PACKAGE" = "NO" ]; then
  echo "RESULT: not compatible - no screenshot/scroll package (Android 14 or older?)."
else
  echo "RESULT: not compatible - the LineageOS partial-screenshot patch is missing."
  echo "        An ordinary screenshot opens the AOSP chip, so the preview activity"
  echo "        (and the module's button) never appears."
fi
echo
echo "The ROM may still have the patch without the settings toggle; see docs/COMPATIBILITY.md."
