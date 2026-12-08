#!/usr/bin/env bash
set -euo pipefail
app_id="${1:-com.glebskorobogatov.subscriptiontracker}"
report_dir=app/build/reports/notifications-api33
mkdir -p "$report_dir"
# Run permission flow first, with no install -g. Runtime denial must be genuine Android state.
failed=0
specs=(NotificationPermissionUiTest:2 NotificationNavigationUiTest:8 NotificationPublisherTest:18 ReminderSystemRegressionTest:15)
runner_args=()
if [ "${GITHUB_HEAD_REF:-}" = 'codex/ui-redesign-r01-r07' ] || [ "${FULL_NOTIFICATION_REGRESSION:-}" = 'true' ]; then
  specs=(NotificationPermissionUiTest:2 NotificationNavigationUiTest:24 NotificationPublisherTest:21 ReminderSystemRegressionTest:15)
  runner_args=(-e timeout_msec 90000)
fi
for spec in "${specs[@]}"; do
  test_class="${spec%:*}"
  expected="${spec##*:}"
  test_log="$report_dir/$test_class.log"
  if ! adb shell am instrument -w -r \
    "${runner_args[@]}" \
    -e class "com.glebskorobogatov.subscriptiontracker.notifications.$test_class" \
    "$app_id.test/androidx.test.runner.AndroidJUnitRunner" > "$test_log" 2>&1; then
    failed=1
  fi
  # Capture only relevant platform diagnostics; this disposable emulator has fake test data.
  adb logcat -d -s BroadcastQueue ActivityManager AndroidRuntime > "$report_dir/$test_class-platform.log" || true
  cat "$test_log"
  if ! grep -Eq "OK \($expected tests?\)" "$test_log" || grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|INSTRUMENTATION_RESULT: shortMsg=|INSTRUMENTATION_STATUS_CODE: -[1-4]' "$test_log"; then
    failed=1
  fi
done
exit "$failed"
