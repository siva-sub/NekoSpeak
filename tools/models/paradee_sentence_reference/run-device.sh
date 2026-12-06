#!/usr/bin/env bash
# Use installed app/test APKs: the production frontend now needs actual APK lexicons and ORT leases.
set -euo pipefail
pkg=${NEKOSPEAK_TEST_PACKAGE:-com.nekospeak.tts.dev}
out=$(adb "$@" shell am instrument -w -e class com.nekospeak.tts.engine.ParadeeDeviceTest "$pkg.test/androidx.test.runner.AndroidJUnitRunner")
printf "%s\n" "$out"
[[ "$out" == *"OK ("* ]]
