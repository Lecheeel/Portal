#!/usr/bin/env bash
# Keep screenshot collection in the same shell as the test command, including on failure.
set -uo pipefail
shard_count="${UI_NUM_SHARDS:-1}"
shard_index="${UI_SHARD_INDEX:-0}"
if ! [[ "$shard_count" =~ ^[1-9][0-9]*$ ]] || ! [[ "$shard_index" =~ ^[0-9]+$ ]]; then
    echo "UI_NUM_SHARDS and UI_SHARD_INDEX must be non-negative integers, with at least one shard" >&2
    exit 2
fi
if (( shard_index >= shard_count )); then
    echo "UI_SHARD_INDEX must be less than UI_NUM_SHARDS" >&2
    exit 2
fi
# Android object/Parcel checks run module helpers inside the test app rather than system_server.
# Match the module's non-SDK API access on this test device, then restore the original policy.
previous_hidden_api_policy=$(adb shell settings get global hidden_api_policy | tr -d '\r')
restore_hidden_api_policy() {
    if [ "$previous_hidden_api_policy" = null ]; then
        adb shell settings delete global hidden_api_policy >/dev/null
    else
        adb shell settings put global hidden_api_policy "$previous_hidden_api_policy"
    fi
}
trap restore_hidden_api_policy EXIT
adb shell settings put global hidden_api_policy 1 || exit 1
test_status=0
# Orchestrator restarts the process for each test. Clear its disposable app data too,
# so an interrupted-scene marker or a backend choice from one fixture cannot enter
# recovery during the next fixture's Application.onCreate.
./gradlew :app:connectedX64DebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.clearPackageData=true \
    -Pandroid.testInstrumentationRunnerArguments.notClass=com.system.location.service.SdkPrivacyUiTest \
    "-Pandroid.testInstrumentationRunnerArguments.numShards=$shard_count" \
    "-Pandroid.testInstrumentationRunnerArguments.shardIndex=$shard_index" \
    --build-cache --stacktrace || test_status=$?
adb pull /sdcard/Download/Portal-ui-captures app/build/ui-captures || true
if (( shard_index != 0 )); then exit "$test_status"; fi
# This script runs only on the designated UI test device/emulator. Preserve captures
# before clearing its test app, then start a new process without consenting fixtures.
runner='com.system.location.service.test/com.system.location.service.PortalTestRunner'
# Connected tests may uninstall their APKs after finishing.
if ! adb install -r app/build/outputs/apk/x64/debug/app-x64-debug.apk || \
    ! adb install -r app/build/outputs/apk/androidTest/x64/debug/app-x64-debug-androidTest.apk; then
    exit 1
fi
if ! adb shell pm list instrumentation | grep -Fq "$runner"; then
    echo "Packaged PortalTestRunner is not installed" >&2
    exit 1
fi
if ! adb shell pm clear com.system.location.service | grep -q Success; then
    echo "Could not clear the UI test application" >&2
    exit 1
fi
mkdir -p app/build
privacy_status=0
adb shell am instrument -w -r -e freshPrivacy true \
    -e class com.system.location.service.SdkPrivacyUiTest "$runner" \
    2>&1 | tee app/build/privacy-instrumentation.txt || privacy_status=$?
# am instrument may return zero even when a test fails or is skipped.
if ! grep -q 'OK (1 test)' app/build/privacy-instrumentation.txt || \
    grep -Eq 'FAILURES|INSTRUMENTATION_FAILED|INSTRUMENTATION_STATUS_CODE: -[234]' app/build/privacy-instrumentation.txt; then
    privacy_status=1
fi
if [ "$test_status" -ne 0 ]; then exit "$test_status"; fi
exit "$privacy_status"
