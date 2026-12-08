#!/usr/bin/env bash
set -euo pipefail

case "${1:-}" in
  plugins)
    scope='KSP plugin configuration'
    gradle_args=(help --info)
    rate_limit='429[ :].*/com/google/devtools/ksp/|/com/google/devtools/ksp/.*429([[:space:]]|$)'
    failure="Plugin \[id: 'com\.google\.devtools\.ksp'.*was not found|Could not (resolve|download).*com\.google\.devtools\.ksp"
    dependency='com\.google\.devtools\.ksp'
    ;;
  lint)
    scope='Android Lint dependency resolution'
    gradle_args=(:app:lintDebug)
    rate_limit='https://(repo\.maven\.apache\.org|repo1\.maven\.org)/maven2/.*Received status code 429 from server'
    failure="Execution failed for task ':app:lint[[:alnum:]]*Debug[[:alnum:]]*'"
    dependency="Could not resolve all (files|artifacts|dependencies) for configuration ':app:"
    ;;
  *)
    printf 'Usage: %s plugins|lint\n' "$0" >&2
    exit 2
    ;;
esac

log=$(mktemp)
trap 'rm -f -- "$log"' EXIT

for attempt in 1 2 3; do
  if ./gradlew "${gradle_args[@]}" --no-daemon --max-workers=2 --console=plain |& tee "$log"; then
    exit 0
  else
    status=$?
  fi

  if (( attempt == 3 )) ||
    ! grep -Eq "$rate_limit" "$log" || ! grep -Eq "$failure" "$log" || ! grep -Eq "$dependency" "$log"; then
    exit "$status"
  fi

  delay=$((attempt * 15))
  printf 'Repository returned HTTP 429. Retrying %s in %d s (attempt %d/3).\n' "$scope" "$delay" "$((attempt + 1))"
  sleep "$delay"
done
