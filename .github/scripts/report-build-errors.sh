#!/usr/bin/env bash
# Turns the interesting lines of a failed Gradle log into GitHub error
# annotations, so the cause is visible on the run summary page.
log="${1:-build.log}"
[ -f "$log" ] || exit 0

lines=$(grep -E -A4 "What went wrong" "$log"; \
        grep -E "^e: |error:|CMake Error|ninja: build stopped|undefined (reference|symbol)|Could not (resolve|find)|AAPT: error|FAILED" "$log")
lines=$(printf '%s\n' "$lines" | awk 'NF && !seen[$0]++' | head -n 90)
[ -n "$lines" ] || lines=$(tail -n 40 "$log")

chunk=""
n=0
flush() {
  [ -n "$chunk" ] || return 0
  local msg="${chunk//'%'/'%25'}"
  msg="${msg//$'\r'/'%0D'}"
  msg="${msg//$'\n'/'%0A'}"
  echo "::error title=Build error::${msg}"
  chunk=""
}
while IFS= read -r line; do
  chunk+="${line:0:400}"$'\n'
  n=$((n + 1))
  if (( n % 15 == 0 )); then flush; fi
done <<< "$lines"
flush
