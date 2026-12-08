#!/usr/bin/env bash
set -euo pipefail

apk=$1
signing=$2
source_sha=$3
build_tools="${ANDROID_HOME:?Android SDK is required}/build-tools/35.0.0"
expected_package="package: name='com.glebskorobogatov.subscriptiontracker.f04test' versionCode='7' versionName='0.7-f04-test'"
verification_args=()

[[ "$source_sha" =~ ^[0-9a-f]{40}$ ]]
package_metadata=$("$build_tools/aapt" dump badging "$apk")
package_line=$(sed -n '/^package: /p' <<< "$package_metadata")
[[ "$package_line" == "$expected_package" || "$package_line" == "$expected_package "* ]]

case "$signing" in
  temporary) purpose='Temporary CI debug certificate. Disposable acceptance only. Do not enter real data.' ;;
  temporary-owner|permanent)
    manifest=$("$build_tools/aapt" dump xmltree "$apk" AndroidManifest.xml)
    [[ "$package_metadata" != *$'\napplication-debuggable'* ]]
    [[ "$manifest" != *ReminderSystemProbeReceiver* && "$manifest" != *IsolatedMainActivity* ]]
    if [[ "$signing" == temporary-owner ]]; then
      purpose='Temporary CI certificate. Non-debuggable optimized APK for synthetic verification only.'
    else
      purpose='Owner-managed permanent F-04 test key. Non-debuggable. Manual acceptance is required before real data.'
    fi
    verification_args=(--min-sdk-version 24)
    ;;
  *) exit 2 ;;
esac

output_dir=$(dirname -- "$apk")
{
  printf '%s\nSource revision: %s\nSigning: %s\n' "$package_line" "$source_sha" "$purpose"
  "$build_tools/apksigner" verify "${verification_args[@]}" --verbose --print-certs "$apk"
} > "$output_dir/apk-metadata.txt"
(cd "$output_dir" && sha256sum -- "$(basename -- "$apk")") > "$output_dir/SHA256SUMS"
