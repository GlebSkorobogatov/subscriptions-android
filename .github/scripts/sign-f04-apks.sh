#!/usr/bin/env bash
set -euo pipefail
umask 077

previous=$1
candidate=$2
output_dir=$3
fixture=${4:-}
sdk="${ANDROID_HOME:?Android SDK is required}/build-tools/35.0.0"
package=com.glebskorobogatov.subscriptiontracker.f04test

for setting in F04_KEYSTORE_B64 F04_KEYSTORE_PASSWORD F04_KEY_ALIAS F04_KEY_PASSWORD F04_CERT_SHA256; do
  if [[ -z "${!setting:-}" ]]; then
    printf 'Missing protected F-04 signing configuration (%s). No acceptance APK was produced.\n' "$setting" >&2
    exit 1
  fi
done
expected=${F04_CERT_SHA256,,}
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || { echo 'Invalid pinned certificate SHA-256.' >&2; exit 1; }

check_package() {
  local badging package_line expected_line
  badging=$("$sdk/aapt" dump badging "$1")
  package_line=$(sed -n '/^package: /p' <<< "$badging")
  expected_line="package: name='$package' versionCode='$2' versionName='$3'"
  [[ "$package_line" == "$expected_line" || "$package_line" == "$expected_line "* ]]
}
check_package "$previous" 6 '0.6-f04-test'
check_package "$candidate" 7 '0.7-f04-test'
if [[ -n "$fixture" ]]; then check_package "$fixture" 6 '0.6-f04-test'; fi
owner_badging=$("$sdk/aapt" dump badging "$candidate")
owner_manifest=$("$sdk/aapt" dump xmltree "$candidate" AndroidManifest.xml)
if [[ "$owner_badging" == *$'\napplication-debuggable'* || "$owner_manifest" == *ReminderSystemProbeReceiver* ||
      "$owner_manifest" == *IsolatedMainActivity* ]]; then
  echo 'Owner signing requires the non-debuggable owner variant.' >&2
  exit 1
fi

private=$(mktemp -d "${RUNNER_TEMP:-/tmp}/f04-signing.XXXXXXXX")
trap 'rm -rf -- "$private"' EXIT
printf '%s' "$F04_KEYSTORE_B64" | base64 --decode > "$private/key.p12"
unset F04_KEYSTORE_B64

sign() {
  local input=$1 output=$2 verification certificate
  if ! "$sdk/apksigner" sign --ks "$private/key.p12" --ks-type PKCS12 \
      --ks-key-alias "$F04_KEY_ALIAS" --ks-pass env:F04_KEYSTORE_PASSWORD \
      --key-pass env:F04_KEY_PASSWORD --v1-signing-enabled false --v2-signing-enabled true \
      --v3-signing-enabled true --v4-signing-enabled false --out "$output" "$input" \
      > "$private/sign.log" 2>&1; then
    echo 'APK signing failed. Verify the protected keystore, alias and passwords.' >&2
    return 1
  fi
  # On the manifest's API 31 floor apksigner verifies v3 only. Check both written blocks.
  verification=$("$sdk/apksigner" verify --min-sdk-version 24 --verbose --print-certs "$output")
  certificate=$(sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' <<< "$verification")
  if [[ "$certificate" != "$expected" ]]; then
    echo 'APK certificate differs from the pinned F-04 SHA-256. No acceptance APK was produced.' >&2
    return 1
  fi
  grep -Fxq 'Verified using v2 scheme (APK Signature Scheme v2): true' <<< "$verification"
  grep -Fxq 'Verified using v3 scheme (APK Signature Scheme v3): true' <<< "$verification"
}

sign "$previous" "$private/baseline.apk"
sign "$candidate" "$private/candidate.apk"
if [[ -n "$fixture" ]]; then sign "$fixture" "$private/seed.apk"; fi
mkdir -p -- "$output_dir"
cp -- "$private/baseline.apk" "$private/candidate.apk" "$output_dir/"
if [[ -n "$fixture" ]]; then cp -- "$private/seed.apk" "$output_dir/"; fi
