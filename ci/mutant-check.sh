#!/usr/bin/env bash
# Checks that the UI tests notice a deliberately broken UI ("mutant").
#
#   ci/mutant-check.sh P3          one mutant
#   ci/mutant-check.sh P1 P2 P5    several, one after another
#
# For each mutant the app starts with -Dlab.mutant=<id> and every UI test runs.
# The mutant is KILLED (good) when at least one test fails, and SURVIVES (bad) when all pass.
# Exits non-zero if any mutant survived. Writes target/mutant-reports/<id>/result.txt
# and keeps the failsafe reports for each mutant next to it.
#
# Pass extra Maven flags in MVN_ARGS, for example MVN_ARGS="-Dskip.npm -Dskip.installnodenpm"
# to reuse an existing frontend build.
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
[[ $# -gt 0 ]] || { echo "usage: $0 P1 [P2 ...]" >&2; exit 2; }

survivors=()
junit_cases=""
for mutant in "$@"; do
  out="target/mutant-reports/$mutant"
  rm -rf target/failsafe-reports "$out"
  mkdir -p "$out"
  echo "=== Mutant $mutant ==="
  # failure.ignore keeps Maven going after test failures, so the failures can be counted below.
  run_build() {
    mvn -B verify -Dskip.unit.tests=true -Djacoco.skip=true -Dlab.mutant="$mutant" \
        -Dmaven.test.failure.ignore=true ${MVN_ARGS:-} > "$out/maven.log" 2>&1
  }
  run_build
  status=$?
  # A build that fails before any test runs (a download refused by Maven Central, for example)
  # says nothing about the mutant, so try once more before reporting an error.
  if [[ $status -ne 0 || ! -f target/failsafe-reports/failsafe-summary.xml ]]; then
    echo "The build failed before the tests ran; retrying once in 30 seconds..."
    grep -m3 '^\[ERROR\]' "$out/maven.log" || true
    mv "$out/maven.log" "$out/maven-first-attempt.log"
    sleep 30
    run_build
    status=$?
  fi
  summary="target/failsafe-reports/failsafe-summary.xml"
  if [[ $status -ne 0 || ! -f "$summary" ]]; then
    echo "ERROR: the build itself failed, so the mutant could not be judged (see $out/maven.log)"
    echo "ERROR" > "$out/result.txt"
    survivors+=("$mutant(error)")
    junit_cases+="<testcase classname=\"UI mutants\" name=\"Mutant $mutant is killed\"><error message=\"The build failed before the tests could judge mutant $mutant; see maven.log\"/></testcase>"
    continue
  fi
  cp target/failsafe-reports/*.xml "$out/" 2>/dev/null || true
  failed=$(sed -n 's:.*<failures>\([0-9]*\)</failures>.*:\1:p; s:.*<errors>\([0-9]*\)</errors>.*:\1:p' "$summary" \
           | awk '{s+=$1} END {print s+0}')
  if [[ "$failed" -gt 0 ]]; then
    echo "KILLED: $failed test(s) failed against mutant $mutant"
    echo "KILLED $failed" > "$out/result.txt"
    junit_cases+="<testcase classname=\"UI mutants\" name=\"Mutant $mutant is killed\"/>"
  else
    echo "SURVIVED: every UI test passed against mutant $mutant"
    echo "SURVIVED 0" > "$out/result.txt"
    survivors+=("$mutant")
    junit_cases+="<testcase classname=\"UI mutants\" name=\"Mutant $mutant is killed\"><failure message=\"Every UI test passed against mutant $mutant: the suite does not notice this bug\"/></testcase>"
  fi
done

mkdir -p target/mutant-reports/junit
echo "<?xml version=\"1.0\"?><testsuite name=\"UI mutants\">$junit_cases</testsuite>" \
  > "target/mutant-reports/junit/mutants-$(IFS=-; echo "$*").xml"

if [[ ${#survivors[@]} -gt 0 ]]; then
  echo "Not killed: ${survivors[*]}"
  exit 1
fi
echo "All mutants killed."
