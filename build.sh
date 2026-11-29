#!/usr/bin/env bash
# GlassTavern: сборка debug APK (Linux/macOS). Нужны JDK 17 и Android SDK (ANDROID_HOME или local.properties).
#   ./build.sh         - только APK (быстро)
#   ./build.sh test    - сначала юнит-тесты, потом APK
set -e
cd "$(dirname "$0")"
if [ ! -f local.properties ]; then
  SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
  [ -d "$SDK/platforms" ] || { echo "Android SDK не найден: поставь Android Studio или задай ANDROID_HOME"; exit 1; }
  echo "sdk.dir=$SDK" > local.properties
fi
if [ "$1" = "test" ]; then ./gradlew :app:testDebugUnitTest --console=plain || echo "[WARN] тесты упали, собираю APK всё равно"; fi
./gradlew :app:assembleDebug --console=plain
mkdir -p dist && cp app/build/outputs/apk/debug/*.apk dist/
echo "Готово: dist/"
