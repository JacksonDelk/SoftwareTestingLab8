#!/usr/bin/env bash
# Runs the Postman collection against the app with Newman.
#
#   ci/run-api-tests.sh            gating suite: Smoke, Students, Courses and rosters
#   ci/run-api-tests.sh defects    the "Known defects" folder only (expected to fail)
#
# Starts the app from target/*.jar unless one is already answering on APP_URL,
# and stops it again afterwards. Build the jar first with:
#   mvn -B package -DskipTests
# Reports go to target/api-reports/<suite>/ (JUnit XML and an HTML report).
set -euo pipefail

SUITE="${1:-gate}"
APP_URL="${APP_URL:-http://localhost:8080}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/target/api-reports/$SUITE"
COLLECTION="$ROOT/api-tests/student-reg.postman_collection.json"
mkdir -p "$OUT"

case "$SUITE" in
  gate)    FOLDERS=(--folder "Smoke" --folder "Students" --folder "Courses and rosters") ;;
  defects) FOLDERS=(--folder "Known defects") ;;
  *) echo "unknown suite: $SUITE (use gate or defects)" >&2; exit 2 ;;
esac

APP_PID=""
cleanup() { if [[ -n "$APP_PID" ]]; then kill "$APP_PID" 2>/dev/null || true; wait "$APP_PID" 2>/dev/null || true; fi; }
trap cleanup EXIT

if ! curl -sf "$APP_URL/v3/api-docs" >/dev/null 2>&1; then
  JAR="$(ls "$ROOT"/target/*.jar 2>/dev/null | grep -v '\.original$' | head -1 || true)"
  if [[ -z "$JAR" ]]; then
    echo "No jar in target/. Run: mvn -B package -DskipTests" >&2
    exit 2
  fi
  echo "Starting $JAR ..."
  java -jar "$JAR" --spring.jpa.show-sql=false > "$OUT/app.log" 2>&1 &
  APP_PID=$!
  for _ in $(seq 1 90); do
    curl -sf "$APP_URL/v3/api-docs" >/dev/null 2>&1 && break
    if ! kill -0 "$APP_PID" 2>/dev/null; then echo "App exited; see $OUT/app.log" >&2; exit 1; fi
    sleep 1
  done
  curl -sf "$APP_URL/v3/api-docs" >/dev/null || { echo "App did not start in 90s" >&2; exit 1; }
fi

# Newman and the HTML reporter are fetched on demand, so nothing has to be installed globally.
npx --yes -p newman@6 -p newman-reporter-htmlextra@1 newman run "$COLLECTION" \
  "${FOLDERS[@]}" \
  --env-var "baseUrl=$APP_URL" \
  --reporters cli,junit,htmlextra \
  --reporter-junit-export "$OUT/newman-junit.xml" \
  --reporter-htmlextra-export "$OUT/newman-report.html" \
  --reporter-htmlextra-title "API tests ($SUITE)" \
  --reporter-htmlextra-browserTitle "API tests ($SUITE)"
