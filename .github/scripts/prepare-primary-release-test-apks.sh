#!/usr/bin/env bash
set -euo pipefail

baseline_dir="$1"
test_dir="$RUNNER_TEMP/primary-test"
unsigned_dir="$RUNNER_TEMP/primary-unsigned"
tools_dir="${ANDROID_HOME:?}/build-tools/35.0.0"
application_id=com.glebskorobogatov.subscriptiontracker
f04_application_id="$application_id.f04test"
gradle=(--no-daemon --max-workers=2 --console=plain)

test "$(git rev-parse HEAD)" = "$PR_HEAD_SHA"
test "$(git -C "$baseline_dir" rev-parse HEAD)" = "$PRIMARY_BASELINE_COMMIT"
mkdir -p "$test_dir" "$unsigned_dir"
./gradlew :app:assembleRelease :app:assembleF04Owner -Pf04DeviceTest=true "${gradle[@]}"
candidate=app/build/outputs/apk/release/app-release-unsigned.apk
f04_candidate=app/build/outputs/apk/f04Owner/app-f04Owner-unsigned.apk
baseline="$baseline_dir/app/build/outputs/apk/release/app-release-unsigned.apk"
fixture="$baseline_dir/app/build/outputs/apk/debug/app-debug.apk"

(
  cd "$baseline_dir"
  ./gradlew :app:assembleRelease :app:assembleDebug -Pf04DeviceTest=true "${gradle[@]}"
)
cp "$fixture" "$test_dir/f04-seed-unsigned.apk"

# The untouched baseline Release has already been built. Adapt only its disposable Debug
# fixture in the second checkout. Its existing shell permission and debuggable checks remain.
probe=app/src/debug/java/com/glebskorobogatov/subscriptiontracker/app/ReminderSystemProbeReceiver.kt
git -C "$baseline_dir" diff HEAD --exit-code -- "$probe"
python3 - "$baseline_dir/$probe" <<'PY'
import sys
from pathlib import Path

probe = Path(sys.argv[1])
source = probe.read_text()
replacements = {
    'if (context.packageName != "com.glebskorobogatov.subscriptiontracker.f04test" ||':
        'if (android.os.Build.HARDWARE !in setOf("ranchu", "goldfish") ||\n'
        '            context.packageName != "com.glebskorobogatov.subscriptiontracker" ||',
    '"F04 Test Service"': '"Primary Test Service"',
    'it.copy(renewalOffsets = setOf(1))':
        'it.copy(renewalOffsets = setOf(1), reminderLocalTime = LocalTime.of(10, 34))',
    '.minusDays(1).atTime(9,0)': '.minusDays(1).atTime(10,34)',
}
for before, after in replacements.items():
    if source.count(before) != 1:
        raise SystemExit(f"Unexpected synthetic fixture source: {before}")
    source = source.replace(before, after)
probe.write_text(source)
PY
(cd "$baseline_dir" && ./gradlew :app:assembleDebug "${gradle[@]}")
git -C "$baseline_dir" restore -- "$probe"

check_release() {
  local apk="$1" app_id="$2" code="$3" version="$4" label="$5" stem="$6"
  local badging="$unsigned_dir/$stem-badging.txt"
  "$tools_dir/aapt" dump badging "$apk" > "$badging"
  "$tools_dir/aapt" dump xmltree "$apk" AndroidManifest.xml > "$unsigned_dir/$stem-manifest.txt"
  grep -Fq "package: name='$app_id' versionCode='$code' versionName='$version'" "$badging"
  grep -Eq "^application: label='$label' icon='[^']+'" "$badging"
  grep -Fq "launchable-activity: name='$application_id.app.MainActivity'" "$badging"
  if grep -Eq 'application-debuggable|application-testOnly|ReminderSystemProbeReceiver|IsolatedMainActivity|StorageFailureTestActivity|LargeFontReviewActivity' \
    "$badging" "$unsigned_dir/$stem-manifest.txt"; then
    echo "Debug component found in $stem" >&2
    return 1
  fi
}
check_release "$baseline" "$application_id" 1 0.1 'Подписки' baseline
check_release "$candidate" "$application_id" 2 1.0.0 'Подписки' candidate
check_release "$f04_candidate" "$f04_application_id" 7 0.7-f04-test 'Подписки · F-04 тест' f04-owner
python3 .github/scripts/f04_apk_inventory.py "$baseline" "$candidate" > "$unsigned_dir/apk-inventory.json"
printf 'baseline=%s\ncandidate=%s\n' "$PRIMARY_BASELINE_COMMIT" "$PR_HEAD_SHA" > "$unsigned_dir/source-revisions.txt"
cp "$candidate" "$unsigned_dir/subscriptions-1.0.0-release-unsigned.apk"
(cd "$unsigned_dir" && sha256sum -- *.apk > SHA256SUMS)
for variant in release f04Owner; do
  mapping="app/build/outputs/mapping/$variant"
  test -s "$mapping/resources.txt"
  worker="$application_id.background.ReminderWorker"
  grep -Fxq "$worker -> $worker:" "$mapping/mapping.txt"
done
cp -R app/build/outputs/mapping/release "$unsigned_dir/r8"

# Require one disposable test key. The keystore is removed before the emulator starts.
umask 077
key_dir=$(mktemp -d "$RUNNER_TEMP/primary-disposable-key.XXXXXXXX")
trap 'rm -rf -- "$key_dir"' EXIT
PRIMARY_TEST_KEY_PASSWORD=$(openssl rand -hex 24)
export PRIMARY_TEST_KEY_PASSWORD
keytool -genkeypair -storetype PKCS12 -keystore "$key_dir/key.p12" \
  -storepass:env PRIMARY_TEST_KEY_PASSWORD -alias ci -keyalg RSA \
  -keysize 2048 -validity 30 -dname 'CN=Subscriptions Primary Synthetic CI'
cert=$(keytool -exportcert -storetype PKCS12 -keystore "$key_dir/key.p12" \
  -storepass:env PRIMARY_TEST_KEY_PASSWORD -alias ci | sha256sum | cut -d ' ' -f1)
sign() {
  local in_apk="$1" output="$test_dir/$2.apk"
  "$tools_dir/zipalign" -c -P 16 4 "$in_apk"
  "$tools_dir/apksigner" sign --ks "$key_dir/key.p12" --ks-key-alias ci \
    --ks-pass env:PRIMARY_TEST_KEY_PASSWORD --key-pass env:PRIMARY_TEST_KEY_PASSWORD \
    --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
    --v4-signing-enabled false --out "$output" "$in_apk"
  "$tools_dir/apksigner" verify --min-sdk-version 24 --verbose --print-certs "$output" > "$test_dir/$2-cert.txt"
  grep -Fxq 'Verified using v2 scheme (APK Signature Scheme v2): true' "$test_dir/$2-cert.txt"
  grep -Fxq 'Verified using v3 scheme (APK Signature Scheme v3): true' "$test_dir/$2-cert.txt"
  grep -Fxq 'Number of signers: 1' "$test_dir/$2-cert.txt"
  grep -Fxq "Signer #1 certificate SHA-256 digest: $cert" "$test_dir/$2-cert.txt"
}

sign "$baseline" baseline
sign "$fixture" primary-seed
sign "$candidate" candidate
sign "$test_dir/f04-seed-unsigned.apk" f04-seed
sign "$f04_candidate" f04-owner
