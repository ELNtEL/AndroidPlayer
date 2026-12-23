#!/bin/bash
# Runs Gradle, and tries again when a download failed: the library servers sometimes turn GitHub's computers away.
for TRY in 1 2 3 4; do
  ./gradlew --console=plain --no-configuration-cache "$@" 2>&1 | tee "$RUNNER_TEMP/gradle.log"
  STATUS=${PIPESTATUS[0]}
  [ "$STATUS" = 0 ] && exit 0
  grep -qE "Could not (resolve|GET|HEAD|download)|could not resolve plugin artifact" "$RUNNER_TEMP/gradle.log" || break
  echo "A download failed (try $TRY)"
  sleep $((TRY * 30))
done
exit "$STATUS"
