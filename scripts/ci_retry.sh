#!/usr/bin/env bash
set -uo pipefail

log="$(mktemp)"
trap 'rm -f "$log"' EXIT

for attempt in 1 2 3; do
  "$@" 2>&1 | tee "$log"
  status="${PIPESTATUS[0]}"
  if [ "$status" -eq 0 ]; then
    exit 0
  fi
  if grep -Eq '429|Could not (GET|HEAD|download)|Could not resolve|Connection (reset|refused)|Read timed out|Temporary failure in name resolution' "$log"; then
    echo "::warning::Dependency download failed (attempt $attempt); retrying in 30s"
    sleep 30
    continue
  fi
  exit "$status"
done

exit 1
