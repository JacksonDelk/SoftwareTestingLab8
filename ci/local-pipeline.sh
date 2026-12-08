#!/usr/bin/env bash
# Runs the same stages as the GitHub Actions pipeline, on your machine, and builds the dashboard.
#
#   ci/local-pipeline.sh            the gating stages: unit, coverage, API, UI  (about 3 minutes)
#   ci/local-pipeline.sh --nightly  also the known-defect report and the UI mutation check
#
# Needs JDK 17+, Maven, Node 20+ (for npm/npx) and Chrome or network access for Selenium Manager.
# Open results/index.html afterwards.
set -uo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
NIGHTLY=false; [[ "${1:-}" == "--nightly" ]] && NIGHTLY=true
rm -rf results target/surefire-reports target/failsafe-reports target/api-reports target/mutant-reports target/ui-screenshots
failed=()
step() { echo; echo "──── $1"; }

step "Frontend unit tests + coverage"
(cd frontend && npm install --no-audit --no-fund --silent && npm run test:ci) || failed+=(frontend-unit)
ci/collect.sh frontend-unit

step "Backend unit tests + coverage gate"
mvn -B -q test -Dskip.npm -Dskip.installnodenpm || failed+=(backend-unit)
ci/collect.sh backend-unit

step "Build the app"
mvn -B -q package -DskipTests -Djacoco.skip=true || { echo "build failed"; exit 1; }

step "API tests"
ci/run-api-tests.sh gate || failed+=(api)
ci/collect.sh api

step "UI tests"
mvn -B verify -Dskip.unit.tests=true -Djacoco.skip=true -Dskip.npm -Dskip.installnodenpm \
    -Dui.excludedGroups=examples,defect || failed+=(ui)
ci/collect.sh ui

if $NIGHTLY; then
  step "Known defects (expected to fail)"
  rm -rf target/surefire-reports
  mvn -B -q test -Dskip.npm -Dskip.installnodenpm -Djacoco.skip=true -Dunit.excludedGroups=none -Dgroups=defect \
      -Dmaven.test.failure.ignore=true
  ci/run-api-tests.sh defects || true
  ci/collect.sh known-defects

  step "UI mutation check"
  MVN_ARGS="-Dskip.npm -Dskip.installnodenpm" ci/mutant-check.sh P1 P2 P3 P4 P5 P6 || failed+=(mutants)
  ci/collect.sh mutants
fi

step "Dashboard"
python3 ci/report.py results
cat results/summary.md
if [[ ${#failed[@]} -gt 0 ]]; then echo "FAILED stages: ${failed[*]}"; exit 1; fi
echo "All stages passed."
