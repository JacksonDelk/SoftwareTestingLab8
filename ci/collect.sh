#!/usr/bin/env bash
# Copies one stage's reports into results/<stage>/ in the layout ci/report.py reads.
#   ci/collect.sh frontend-unit|backend-unit|api|ui|mutants|known-defects [RESULTS_DIR]
# Missing files are skipped, so it is safe to call after a failed step.
set -uo pipefail
STAGE="$1"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEST="${2:-$ROOT/results}/$STAGE"
mkdir -p "$DEST/junit" "$DEST/html"
cd "$ROOT"

copy() { [[ -e "$1" ]] && cp -r "$1" "$2" || true; }

case "$STAGE" in
  frontend-unit)
    copy frontend/reports/junit.xml "$DEST/junit/vitest.xml"
    copy frontend/reports/coverage/coverage-summary.json "$DEST/"
    [[ -d frontend/reports/coverage ]] && cp -r frontend/reports/coverage "$DEST/html/coverage" ;;
  backend-unit)
    cp target/surefire-reports/TEST-*.xml "$DEST/junit/" 2>/dev/null
    copy target/site/jacoco/jacoco.csv "$DEST/"
    [[ -d target/site/jacoco ]] && cp -r target/site/jacoco "$DEST/html/jacoco" ;;
  api)
    copy target/api-reports/gate/newman-junit.xml "$DEST/junit/newman.xml"
    copy target/api-reports/gate/newman-report.html "$DEST/html/api-report.html" ;;
  ui)
    cp target/failsafe-reports/TEST-*.xml "$DEST/junit/" 2>/dev/null
    if compgen -G "target/ui-screenshots/*.png" >/dev/null; then
      mkdir -p "$DEST/screenshots" && cp target/ui-screenshots/*.png "$DEST/screenshots/"
    fi ;;
  mutants)
    cp target/mutant-reports/junit/*.xml "$DEST/junit/" 2>/dev/null
    for log in target/mutant-reports/*/maven*.log; do
      [[ -f "$log" ]] || continue
      mkdir -p "$DEST/logs"
      name="$(basename "$(dirname "$log")")"
      [[ "$(basename "$log")" == maven-first-attempt.log ]] && name="$name-first-attempt"
      cp "$log" "$DEST/logs/$name.log"
    done ;;
  known-defects)
    cp target/surefire-reports/TEST-*.xml "$DEST/junit/" 2>/dev/null
    copy target/api-reports/defects/newman-junit.xml "$DEST/junit/newman-defects.xml"
    copy target/api-reports/defects/newman-report.html "$DEST/html/api-defects-report.html" ;;
  *) echo "unknown stage: $STAGE" >&2; exit 2 ;;
esac
echo "Collected $STAGE -> $DEST ($(ls "$DEST/junit" | wc -l) report file(s))"
