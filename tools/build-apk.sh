#!/usr/bin/env bash
# Web ゲームをビルドして、署名済みの Android APK を dist/WIRED.apk と dist/TEXER.apk に出力する
set -euo pipefail
cd "$(dirname "$0")/.."
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
[ -f android/local.properties ] || echo "sdk.dir=$ANDROID_HOME" > android/local.properties
npm run build
(cd android && ./gradlew assembleRelease --no-daemon)
mkdir -p dist
cp android/app/build/outputs/apk/wired/release/app-wired-release.apk dist/WIRED.apk
cp android/app/build/outputs/apk/texer/release/app-texer-release.apk dist/TEXER.apk
ls -la dist
