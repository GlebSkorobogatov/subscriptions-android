#!/usr/bin/env bash
set -euo pipefail

log=$(mktemp)
trap 'rm -f -- "$log"' EXIT

for attempt in 1 2 3; do
  if ./gradlew help --no-daemon --max-workers=2 --console=plain --info |& tee "$log"; then
    exit 0
  else
    status=$?
  fi

  if (( attempt == 3 )) ||
    ! grep -Eq '429[ :].*/com/google/devtools/ksp/|/com/google/devtools/ksp/.*429([[:space:]]|$)' "$log" ||
    ! grep -Eq "Plugin \[id: 'com\.google\.devtools\.ksp'.*was not found|Could not (resolve|download).*com\.google\.devtools\.ksp" "$log"; then
    exit "$status"
  fi

  delay=$((attempt * 15))
  printf 'KSP repository returned HTTP 429. Retrying plugin configuration in %d s (attempt %d/3).\n' "$delay" "$((attempt + 1))"
  sleep "$delay"
done
