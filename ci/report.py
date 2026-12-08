#!/usr/bin/env python3
"""Builds the test dashboard from the results of every pipeline stage.

Usage:  python3 ci/report.py RESULTS_DIR [--github]

RESULTS_DIR holds one folder per stage (see STAGES below), each with:
  junit/*.xml              JUnit XML reports (Surefire, Failsafe, Vitest and Newman all write this format)
  jacoco.csv               backend coverage (optional)
  coverage-summary.json    frontend coverage (optional)
  html/                    the stage's own detailed reports, linked from the dashboard (optional)
  screenshots/*.png        UI failure screenshots (optional)

Writes RESULTS_DIR/index.html (the dashboard) and RESULTS_DIR/summary.md (the same, as Markdown).
With --github it also appends summary.md to the job summary and prints an error annotation
for each failing test, so failures show on the run page and in the pull request.
"""
import csv
import html
import json
import os
import re
import sys
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# Order, titles and meaning of the stages. "gate" stages block a merge when they fail.
# "known-defects" holds tests that document open bugs: there, a failure is expected.
STAGES = [
    ("frontend-unit", "Frontend unit tests", "Vitest + Testing Library, jsdom", "gate"),
    ("backend-unit", "Backend unit tests", "JUnit 5 + Mockito + MockMvc", "gate"),
    ("api", "API tests", "Postman collection run by Newman", "gate"),
    ("ui", "UI end-to-end tests", "Selenium + headless Chrome", "gate"),
    ("mutants", "UI mutation check", "do the UI tests catch a deliberately broken UI?", "gate"),
    ("known-defects", "Known defects", "tests for open bugs from Lab 6, expected to fail", "known"),
]


# ---------------------------------------------------------------- reading results

def read_junit(folder):
    cases = []
    for path in sorted(folder.glob("*.xml")):
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError:
            continue
        suites = [root] if root.tag == "testsuite" else list(root.iter("testsuite")) or [root]
        for suite in suites:
            cases.extend(read_suite(suite, path))
    return cases


def read_suite(suite, path):
    cases = []
    suite_name = suite.get("name") or ""
    for case in suite.findall("testcase"):
        outcome, message, detail = "passed", "", ""
        for tag in ("failure", "error"):
            node = case.find(tag)
            if node is not None:
                outcome = "failed"
                message = node.get("message") or ""
                detail = (node.text or "").strip()
                break
        if outcome == "passed" and case.find("skipped") is not None:
            outcome = "skipped"
        group = case.get("classname") or suite_name or path.stem
        if " / " in suite_name:          # Newman: "Folder / Request name" reads better
            group = suite_name
        elif re.fullmatch(r"[\w$.]+\.[\w$]+", group):  # Java: show the class, not the package
            group = group.rsplit(".", 1)[-1]
        cases.append({
            "group": group,
            "name": case.get("name") or "?",
            "outcome": outcome,
            "message": first_line(message or detail),
            "detail": detail[:4000],
            "time": float(case.get("time") or 0),
        })
    return cases


def first_line(text):
    for line in (text or "").splitlines():
        if line.strip():
            return line.strip()[:300]
    return ""


def read_jacoco(path):
    rows = list(csv.DictReader(path.open()))
    def pct(kind):
        covered = sum(int(r[kind + "_COVERED"]) for r in rows)
        missed = sum(int(r[kind + "_MISSED"]) for r in rows)
        return 100.0 * covered / (covered + missed) if covered + missed else 100.0
    pom = (ROOT / "pom.xml").read_text()
    def minimum(name):
        m = re.search(rf"<coverage\.{name}\.minimum>([\d.]+)<", pom)
        return float(m.group(1)) * 100 if m else None
    return [("Lines", pct("LINE"), minimum("line")), ("Branches", pct("BRANCH"), minimum("branch"))]


def read_vitest_coverage(path):
    total = json.loads(path.read_text())["total"]
    config = (ROOT / "frontend" / "vitest.config.ts").read_text()
    def minimum(name):
        m = re.search(rf"\b{name}:\s*([\d.]+)", config)
        return float(m.group(1)) if m else None
    return [(label, total[key]["pct"], minimum(key))
            for label, key in (("Lines", "lines"), ("Branches", "branches"), ("Functions", "functions"))]


# GitHub job id(s) behind each stage, used to explain a stage that has no results.
JOBS = {"frontend-unit": ["frontend-unit"], "backend-unit": ["backend-unit"], "api": ["api"], "ui": ["ui"],
        "mutants": ["mutants"], "known-defects": ["known-defects"]}


def skipped_stage(key, title, tool, kind, needs):
    """A stage with no results: say whether it was skipped by design or because something failed."""
    results = [needs.get(job, {}).get("result") for job in JOBS[key]]
    if "failure" in results:
        return {"key": key, "title": title, "tool": tool, "kind": kind, "cases": [],
                "skip_reason": "The job failed before it produced any test results (for example a compile "
                               "or build error). Open its log from the workflow run.",
                "counts": {"passed": 0, "failed": 0, "skipped": 0}, "coverage": [], "coverage_ok": True,
                "status": "failed", "links": [], "screenshots": [], "time": 0}
    if not needs or "skipped" not in results:
        return None
    unit_failed = any(needs.get(j, {}).get("result") == "failure" for j in ("frontend-unit", "backend-unit"))
    if key == "mutants" and needs.get("ui", {}).get("result") == "failure":
        reason = "Skipped: the UI tests failed, so checking them against broken UIs would mean nothing."
    elif key not in ("frontend-unit", "backend-unit") and unit_failed:
        reason = "Skipped: a unit-test stage failed first. Fix that, and this stage runs."
    elif key in ("mutants", "known-defects"):
        reason = "Not part of this run: it runs nightly, or by hand from the Actions tab."
    else:
        reason = "Not part of this run: it runs on pull requests to main, on main and nightly."
    return {"key": key, "title": title, "tool": tool, "kind": kind, "cases": [], "skip_reason": reason,
            "counts": {"passed": 0, "failed": 0, "skipped": 0}, "coverage": [], "coverage_ok": True,
            "status": "skipped-stage", "links": [], "screenshots": [], "time": 0}


def load_stage(results, key, title, tool, kind, needs=None):
    folder = results / key
    if not folder.is_dir():
        return skipped_stage(key, title, tool, kind, needs or {})
    cases = read_junit(folder / "junit")
    coverage = []
    if (folder / "jacoco.csv").is_file():
        coverage = read_jacoco(folder / "jacoco.csv")
    elif (folder / "coverage-summary.json").is_file():
        coverage = read_vitest_coverage(folder / "coverage-summary.json")
    counts = {o: sum(1 for c in cases if c["outcome"] == o) for o in ("passed", "failed", "skipped")}
    coverage_ok = all(minimum is None or value + 1e-9 >= minimum for _, value, minimum in coverage)
    job_failed = any((needs or {}).get(job, {}).get("result") == "failure" for job in JOBS[key])
    note = None
    if kind == "known":
        status = "info"
    elif not cases:
        status = "failed" if job_failed else "missing"
        if job_failed:
            note = ("The job failed before it produced any test results (for example a compile "
                    "or build error). Open its log from the workflow run.")
    elif counts["failed"] or not coverage_ok:
        status = "failed"
    elif job_failed:
        status = "failed"   # e.g. a build step failed after the tests had passed
    else:
        status = "passed"
    links = []
    html_dir = folder / "html"
    if html_dir.is_dir():
        for child in sorted(html_dir.iterdir()):
            if child.is_file() and child.suffix == ".html":
                links.append(child.relative_to(results).as_posix())
            elif child.is_dir() and (child / "index.html").is_file():
                links.append((child / "index.html").relative_to(results).as_posix())
    shots = sorted(p.relative_to(results).as_posix() for p in (folder / "screenshots").glob("*.png")) \
        if (folder / "screenshots").is_dir() else []
    return {"key": key, "title": title, "tool": tool, "kind": kind, "cases": cases, "counts": counts,
            "skip_reason": note,
            "coverage": coverage, "coverage_ok": coverage_ok, "status": status, "links": links,
            "screenshots": shots, "time": sum(c["time"] for c in cases)}


def screenshot_for(stage, case):
    for shot in stage["screenshots"]:
        stem = Path(shot).stem
        short_group = case["group"].split(".")[-1]
        if stem.startswith(short_group) and stem.endswith(re.sub(r"\(.*", "", case["name"])):
            return shot
    return None


# ---------------------------------------------------------------- run context

def run_context():
    env = os.environ
    ctx = {"when": datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")}
    if env.get("GITHUB_RUN_ID"):
        server = env.get("GITHUB_SERVER_URL", "https://github.com")
        repo = env.get("GITHUB_REPOSITORY", "")
        ctx.update({
            "event": env.get("GITHUB_EVENT_NAME", ""),
            "ref": env.get("GITHUB_HEAD_REF") or env.get("GITHUB_REF_NAME", ""),
            "sha": env.get("GITHUB_SHA", "")[:7],
            "run_url": f"{server}/{repo}/actions/runs/{env['GITHUB_RUN_ID']}",
            "commit_url": f"{server}/{repo}/commit/{env.get('GITHUB_SHA', '')}",
        })
    else:
        ctx["event"] = "local run"
    return ctx


# ---------------------------------------------------------------- HTML

STATUS_LABEL = {"passed": "Passed", "failed": "Failed", "missing": "No results", "info": "Report only",
                "skipped-stage": "Skipped"}
CSS = """
:root { --ok:#1a7f37; --ok-bg:#dafbe1; --bad:#cf222e; --bad-bg:#ffebe9; --warn:#9a6700; --warn-bg:#fff8c5;
        --info:#0969da; --info-bg:#ddf4ff; --ink:#1f2328; --muted:#59636e; --line:#d1d9e0; --bg:#f6f8fa; }
* { box-sizing: border-box; }
body { margin:0; font:15px/1.5 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif; color:var(--ink); background:var(--bg); }
main { max-width:1100px; margin:0 auto; padding:24px 20px 60px; }
h1 { font-size:22px; margin:0 0 4px; } h2 { font-size:18px; margin:32px 0 12px; }
.meta { color:var(--muted); font-size:13px; } .meta a { color:inherit; }
.banner { display:flex; align-items:center; gap:14px; margin:18px 0 8px; padding:16px 20px; border-radius:10px;
          font-size:18px; font-weight:600; border:1px solid; }
.banner.passed { background:var(--ok-bg); color:var(--ok); border-color:#aceebb; }
.banner.failed { background:var(--bad-bg); color:var(--bad); border-color:#ffcecb; }
.banner .big { font-size:30px; line-height:1; }
.grid { display:grid; grid-template-columns:repeat(auto-fill,minmax(250px,1fr)); gap:12px; }
.card { background:#fff; border:1px solid var(--line); border-left:6px solid var(--line); border-radius:8px; padding:14px 16px;
        text-decoration:none; color:inherit; display:block; }
.card:hover { box-shadow:0 2px 8px rgba(0,0,0,.08); }
.card.passed { border-left-color:var(--ok); } .card.failed { border-left-color:var(--bad); }
.card.missing, .card.skipped-stage { border-left-color:#8c959f; } .card.skipped-stage { opacity:.75; } .card.info { border-left-color:var(--info); }
.card h3 { margin:0; font-size:15px; } .card .tool { color:var(--muted); font-size:12px; margin-bottom:8px; }
.pill { display:inline-block; font-size:12px; font-weight:600; padding:1px 8px; border-radius:999px; }
.pill.passed { background:var(--ok-bg); color:var(--ok); } .pill.failed { background:var(--bad-bg); color:var(--bad); }
.pill.missing, .pill.skipped-stage { background:#eaeef2; color:var(--muted); } .pill.info { background:var(--info-bg); color:var(--info); }
.pill.skipped { background:#eaeef2; color:var(--muted); } .pill.fixed { background:var(--warn-bg); color:var(--warn); }
.counts { margin:8px 0 4px; font-variant-numeric:tabular-nums; }
.counts b.ok { color:var(--ok); } .counts b.bad { color:var(--bad); }
.cov { font-size:12px; margin-top:6px; } .bar { height:6px; background:#eaeef2; border-radius:3px; position:relative; margin:2px 0 6px; }
.bar span { display:block; height:100%; border-radius:3px; background:var(--ok); } .bar span.low { background:var(--bad); }
.bar i { position:absolute; top:-3px; width:2px; height:12px; background:var(--ink); }
table { width:100%; border-collapse:collapse; background:#fff; border:1px solid var(--line); border-radius:8px; overflow:hidden; }
th, td { text-align:left; padding:8px 12px; border-bottom:1px solid var(--line); vertical-align:top; font-size:14px; }
th { background:#f6f8fa; font-size:12px; text-transform:uppercase; letter-spacing:.03em; color:var(--muted); }
tr:last-child td { border-bottom:none; }
td.msg { font-family:ui-monospace,SFMono-Regular,Menlo,monospace; font-size:12.5px; color:var(--bad); word-break:break-word; }
.where { color:var(--muted); font-size:12px; }
details { background:#fff; border:1px solid var(--line); border-radius:8px; margin:8px 0; }
summary { cursor:pointer; padding:10px 14px; font-weight:600; }
details table { border:none; border-top:1px solid var(--line); border-radius:0; }
pre { white-space:pre-wrap; font-size:12px; margin:6px 0 0; max-height:220px; overflow:auto; background:#f6f8fa; padding:8px; border-radius:6px; }
.links a { margin-right:12px; font-size:13px; }
.empty { color:var(--muted); font-style:italic; }
"""


def esc(s):
    return html.escape(str(s), quote=True)


def coverage_html(stage):
    parts = []
    for label, value, minimum in stage["coverage"]:
        low = minimum is not None and value + 1e-9 < minimum
        marker = f'<i style="left:{minimum:.1f}%" title="minimum {minimum:.0f}%"></i>' if minimum is not None else ""
        need = f" (min {minimum:.0f}%)" if minimum is not None else ""
        parts.append(f'<div class="cov">{label} coverage <b>{value:.1f}%</b>{need}'
                     f'<div class="bar"><span class="{"low" if low else ""}" style="width:{value:.1f}%"></span>{marker}</div></div>')
    return "".join(parts)


def card_html(stage):
    c = stage["counts"]
    if stage.get("skip_reason"):
        counts = f'<span class="empty">{esc(stage["skip_reason"])}</span>'
    elif stage["kind"] == "known":
        counts = (f'<b class="bad">{c["failed"]}</b> still open · '
                  f'<b class="ok">{c["passed"]}</b> fixed' if stage["cases"] else '<span class="empty">not run</span>')
    elif stage["cases"]:
        counts = (f'<b class="ok">{c["passed"]}</b> passed · <b class="{"bad" if c["failed"] else ""}">{c["failed"]}</b> failed'
                  + (f' · {c["skipped"]} skipped' if c["skipped"] else "") + f' · {stage["time"]:.0f}s')
    else:
        counts = '<span class="empty">This stage did not run or produced no report.</span>'
    note = ""
    if stage["coverage"] and not stage["coverage_ok"]:
        note = '<div class="cov" style="color:var(--bad)"><b>Coverage is below the minimum.</b></div>'
    return (f'<a class="card {stage["status"]}" href="#stage-{stage["key"]}">'
            f'<h3>{esc(stage["title"])} <span class="pill {stage["status"]}">{STATUS_LABEL[stage["status"]]}</span></h3>'
            f'<div class="tool">{esc(stage["tool"])}</div><div class="counts">{counts}</div>'
            f'{coverage_html(stage)}{note}</a>')


def failure_rows(stages):
    rows = []
    for stage in stages:
        if stage["kind"] == "known":
            continue
        if stage["status"] == "failed" and not stage["counts"]["failed"] and stage["coverage_ok"]:
            rows.append(f'<tr><td><span class="pill failed">{esc(stage["title"])}</span></td><td><b>(whole stage)</b></td>'
                        f'<td class="msg">{esc(stage.get("skip_reason") or "The job failed; open its log.")}</td></tr>')
        for case in stage["cases"]:
            if case["outcome"] != "failed":
                continue
            shot = screenshot_for(stage, case)
            shot_link = f'<br><a href="{esc(shot)}">screenshot</a>' if shot else ""
            rows.append(f'<tr><td><span class="pill failed">{esc(stage["title"])}</span></td>'
                        f'<td><b>{esc(case["name"])}</b><div class="where">{esc(case["group"])}</div>{shot_link}</td>'
                        f'<td class="msg">{esc(case["message"]) or "(no message)"}'
                        + (f'<details><summary>details</summary><pre>{esc(case["detail"])}</pre></details>' if case["detail"] else "")
                        + "</td></tr>")
    return rows


def stage_detail_html(stage):
    links = "".join(f'<a href="{esc(link)}">{esc(link.split("/html/", 1)[-1].replace("/index.html", ""))}</a>'
                    for link in stage["links"])
    shots = "".join(f'<a href="{esc(s)}">{esc(Path(s).name)}</a>' for s in stage["screenshots"])
    order = {"failed": 0, "skipped": 1, "passed": 2}
    rows = []
    for case in sorted(stage["cases"], key=lambda c: (order[c["outcome"]], c["group"], c["name"])):
        outcome = case["outcome"]
        label = outcome
        if stage["kind"] == "known":
            label, outcome = ("open bug", "info") if outcome == "failed" else ("fixed? remove the tag", "fixed")
        rows.append(f'<tr><td><span class="pill {outcome}">{label}</span></td><td>{esc(case["name"])}'
                    f'<div class="where">{esc(case["group"])}</div></td>'
                    f'<td class="msg">{esc(case["message"]) if case["outcome"] == "failed" else ""}</td></tr>')
    table = (f'<table><tr><th style="width:110px">Result</th><th>Test</th><th>Message</th></tr>{"".join(rows)}</table>'
             if rows else '<p class="empty" style="padding:0 14px">No tests reported.</p>')
    extra = ""
    if links or shots:
        extra = f'<div class="links" style="padding:0 14px 10px">Detailed reports: {links} {shots}</div>'
    is_open = " open" if stage["status"] == "failed" else ""
    c = stage["counts"]
    return (f'<details id="stage-{stage["key"]}"{is_open}><summary>{esc(stage["title"])} — '
            f'{c["passed"]} passed, {c["failed"]} failed, {c["skipped"]} skipped</summary>{extra}{table}</details>')


def reports_html(stages):
    links = []
    for stage in stages:
        for link in stage["links"]:
            label = link.split("/html/", 1)[-1].replace("/index.html", "").replace(".html", "")
            label = {"coverage": "frontend coverage", "jacoco": "backend coverage (JaCoCo)",
                     "api-report": "API report (Newman)", "api-defects-report": "known-defect API report"}.get(label, label)
            links.append(f'<a href="{esc(link)}">{esc(label)}</a>')
        if stage["screenshots"]:
            links.append(f'<a href="#stage-{stage["key"]}">{len(stage["screenshots"])} UI failure screenshot(s)</a>')
    return f'<p class="links"><b>Detailed reports:</b> {"".join(links)}</p>' if links else ""


def build_html(stages, ctx, overall):
    failures = failure_rows(stages)
    gate_failed = sum(1 for s in stages if s["kind"] == "gate" and s["status"] == "failed")
    total = sum(len(s["cases"]) for s in stages if s["kind"] == "gate")
    if overall == "passed":
        banner = f'<div class="banner passed"><span class="big">✔</span> All {total} gating tests passed</div>'
    else:
        banner = (f'<div class="banner failed"><span class="big">✘</span> {len(failures)} failing test(s) in '
                  f'{gate_failed} stage(s) — see “What failed” below</div>')
    meta = [ctx["when"], ctx.get("event", "")]
    if ctx.get("ref"):
        meta.append(f'branch <b>{esc(ctx["ref"])}</b>')
    if ctx.get("sha"):
        meta.append(f'commit <a href="{esc(ctx["commit_url"])}">{esc(ctx["sha"])}</a>')
    if ctx.get("run_url"):
        meta.append(f'<a href="{esc(ctx["run_url"])}">workflow run and logs</a>')
    fail_section = (f'<table><tr><th style="width:170px">Stage</th><th>Test</th><th>Why it failed</th></tr>{"".join(failures)}</table>'
                    if failures else '<p class="empty">Nothing failed.</p>')
    coverage_fail = [s["title"] for s in stages if s["coverage"] and not s["coverage_ok"]]
    if coverage_fail:
        fail_section = (f'<p style="color:var(--bad)"><b>Coverage below the minimum in: {esc(", ".join(coverage_fail))}.</b> '
                        'Add tests or check what code was added without tests.</p>' + fail_section)
    return f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{"✔" if overall == "passed" else "✘"} Test dashboard — Student Registration</title><style>{CSS}</style></head>
<body><main>
<h1>Student Registration — test dashboard</h1>
<div class="meta">{" · ".join(m for m in meta if m)}</div>
{banner}
<div class="grid">{"".join(card_html(s) for s in stages)}</div>
{reports_html(stages)}
<h2>What failed</h2>
{fail_section}
<h2>Every test, by stage</h2>
{"".join(stage_detail_html(s) for s in stages if s["cases"])}
</main></body></html>
"""


# ---------------------------------------------------------------- Markdown and annotations

ICON = {"passed": "✅", "failed": "❌", "missing": "⚪", "info": "ℹ️", "skipped-stage": "⏭️"}


def build_markdown(stages, ctx, overall):
    out = ["## " + ("✅ All gating tests passed" if overall == "passed" else "❌ Tests failed"), ""]
    out += ["| | Stage | Passed | Failed | Skipped | Coverage |", "|---|---|---:|---:|---:|---|"]
    for s in stages:
        c = s["counts"]
        cov = ", ".join(f"{label} {value:.1f}%" + (f" (min {m:.0f}%)" if m is not None else "")
                        + (" ⚠️" if m is not None and value + 1e-9 < m else "")
                        for label, value, m in s["coverage"]) or "—"
        title = s["title"] + (" *(expected to fail; report only)*" if s["kind"] == "known" else "")
        if s.get("skip_reason"):
            out.append(f"| {ICON[s['status']]} | {title} | — | — | — | {s['skip_reason']} |")
        elif not s["cases"]:
            out.append(f"| {ICON[s['status']]} | {title} | — | — | — | {cov} |")
        else:
            out.append(f"| {ICON[s['status']]} | {title} | {c['passed']} | {c['failed']} | {c['skipped']} | {cov} |")
    failures = [(s, c) for s in stages if s["kind"] != "known" for c in s["cases"] if c["outcome"] == "failed"]
    failures += [(s, {"name": "(whole stage)", "group": "", "message": s.get("skip_reason") or "The job failed; open its log."})
                 for s in stages if s["kind"] != "known" and s["status"] == "failed"
                 and not s["counts"]["failed"] and s["coverage_ok"]]
    if failures:
        out += ["", "### What failed", "", "| Stage | Test | Why |", "|---|---|---|"]
        for s, c in failures[:50]:
            msg = (c["message"] or "(no message)").replace("|", "\\|")
            out.append(f"| {s['title']} | **{c['name']}**<br><sub>{c['group']}</sub> | `{msg}` |")
        if len(failures) > 50:
            out.append(f"| | …and {len(failures) - 50} more (see the dashboard) | |")
    known = next((s for s in stages if s["kind"] == "known" and s["cases"]), None)
    if known:
        fixed = [c for c in known["cases"] if c["outcome"] == "passed"]
        out += ["", f"**Known defects:** {known['counts']['failed']} still open, {len(fixed)} now passing."]
        for c in fixed:
            out.append(f"- 🎉 `{c['name']}` passes now: the bug looks fixed, so move this test into the gating suite.")
    out += ["", "Open the **test-dashboard** artifact (index.html) for every test, coverage reports and UI screenshots."]
    return "\n".join(out) + "\n"


def annotate(stages):
    for s in stages:
        if s["kind"] == "known":
            continue
        for c in s["cases"]:
            if c["outcome"] == "failed":
                msg = (c["message"] or "failed").replace("%", "%25").replace("\r", "").replace("\n", "%0A")
                print(f"::error title={s['title']}: {c['name']}::{msg}")
        if s["coverage"] and not s["coverage_ok"]:
            print(f"::error title={s['title']}: coverage::Coverage is below the minimum")


# ---------------------------------------------------------------- main

def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    results = Path(sys.argv[1]).resolve()
    needs = json.loads(os.environ.get("NEEDS_JSON") or "{}")
    stages = [s for s in (load_stage(results, *spec, needs=needs) for spec in STAGES) if s is not None]
    overall = "failed" if any(s["status"] in ("failed",) for s in stages if s["kind"] == "gate") else "passed"
    ctx = run_context()
    (results / "index.html").write_text(build_html(stages, ctx, overall), encoding="utf-8")
    markdown = build_markdown(stages, ctx, overall)
    (results / "summary.md").write_text(markdown, encoding="utf-8")
    if "--github" in sys.argv:
        summary_file = os.environ.get("GITHUB_STEP_SUMMARY")
        if summary_file:
            with open(summary_file, "a", encoding="utf-8") as f:
                f.write(markdown)
        annotate(stages)
    print(f"Dashboard: {results / 'index.html'} ({overall})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
