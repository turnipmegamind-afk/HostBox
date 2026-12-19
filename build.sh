#!/bin/sh
# Requires JDK 17+, Android SDK (ANDROID_HOME) with platform 35, and network access.
set -eu
cd "$(dirname "$0")"
python3 scripts/fetch-proot.py
sh scripts/bundle-wa-modules.sh
sh scripts/bundle-adminer.sh
sh ./gradlew :core:test assembleRelease
ls app/build/outputs/apk/release/*.apk
