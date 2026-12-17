"""Independent T16 acceptance checks; Python standard library only.

Executes the unchanged reviewer reference, parses real exported CSVs and checks
recorded HTTP timings. Does not load private configuration or connect to a DB.
"""
import argparse
import csv
import hashlib
import importlib.util
import json
import math
import re
import statistics
import sys
from collections import Counter
from decimal import Decimal, ROUND_HALF_UP
from pathlib import Path

sys.dont_write_bytecode = True
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--reference', required=True, type=Path)
parser.add_argument('--available', action='store_true', help='Check completed snapshots only; not final acceptance.')
args = parser.parse_args()
repo = Path(__file__).resolve().parents[2]
runtime = repo / 'apps/SE-form-backend/target/t16-runtime'
out = runtime / 'output'
checks = []


def check(value, label):
    checks.append(dict(label=label, passed=bool(value)))


def load(file):
    return json.loads(file.read_text(encoding='utf-8-sig'))


def grade_text(value):
    return '' if value is None else str(Decimal(str(value)).quantize(Decimal('0.1'), rounding=ROUND_HALF_UP))


def peak_concurrency(rows):
    events = [(r['startedMs'], 1) for r in rows] + [(r['startedMs'] + r['ms'], -1) for r in rows]
    active = peak = 0
    for _, change in sorted(events):
        active += change
        peak = max(peak, active)
    return peak


reference_before = args.reference.read_bytes()
spec = importlib.util.spec_from_file_location('t16_reference', args.reference)
reference = importlib.util.module_from_spec(spec)
spec.loader.exec_module(reference)
oracle = []
exports_checked = []
support_errors = []


def compare_exports(snapshot):
    week = snapshot['week']
    for meta in snapshot['exports']:
        kind = meta['kind']
        category = 'grades' if kind.endswith('grades') else 'records' if kind == 'votes' else 'forms'
        file = out / category / meta['relativePath']
        raw = file.read_bytes()
        check(not raw.startswith(b'\xef\xbb\xbf') and raw.endswith(b'\r\n'), f'w{week}/{kind}: UTF-8 no BOM, final CRLF')
        with file.open(encoding='utf-8', newline='') as stream:
            reader = csv.DictReader(stream)
            fields = reader.fieldnames
            rows = list(reader)
        headers = {
            'reviewer-grades': ['week', 'reviewerId', 'supportA', 'supportC', 'grade'],
            'presenter-grades': ['week', 'presenterId', 'grade'],
            'submissions': ['week', 'reviewerId', 'bestPresenterId', 'worstPresenterId', 'comment', 'submissionDateTime'],
            'votes': ['week', 'reviewerId', 'presenterId', 'score'],
            'absences': ['week', 'studentId', 'leave'],
        }
        check(fields == headers[kind], f'w{week}/{kind}: exact header')
        check(len(rows) == meta['rowCount'] and meta['generatedAt'].endswith('+08:00'), f'w{week}/{kind}: metadata')
        if kind == 'reviewer-grades':
            expected = [dict(week=str(week), reviewerId=g['reviewerId'],
                             supportA='' if g['supportA'] is None else g['supportA'],
                             supportC='' if g['supportC'] is None else g['supportC'], grade=grade_text(g['grade']))
                        for g in snapshot['reviewerGrades']]
            normalized = [dict(r, supportA='' if r['supportA'] == '' else float(r['supportA']),
                               supportC='' if r['supportC'] == '' else float(r['supportC'])) for r in rows]
            check(normalized == expected, f'w{week}/{kind}: every raw support, half-up grade and empty NULL')
        elif kind == 'presenter-grades':
            expected = [dict(week=str(week), presenterId=g['presenterId'], grade=grade_text(g['grade'])) for g in snapshot['presenterGrades']]
            check(rows == expected, f'w{week}/{kind}: every half-up grade and empty NULL')
        elif kind == 'submissions':
            expected = [{k: '' if v is None else str(v) for k, v in row.items()} for row in snapshot['submissions']]
            check(rows == expected, f'w{week}/{kind}: every ID, choice, multiline/quoted comment and +08 timestamp')
        elif kind == 'votes':
            expected = []
            participating = [g['presenterId'] for g in snapshot['presenterGrades'] if g['grade'] not in (None, 0)]
            for row in snapshot['submissions']:
                if row['bestPresenterId'] is not None:
                    for p in participating:
                        expected.append(dict(week=str(week), reviewerId=row['reviewerId'], presenterId=p,
                                             score='A' if p == row['bestPresenterId'] else 'C' if p == row['worstPresenterId'] else 'B'))
            check(rows == expected, f'w{week}/{kind}: all raw ballots including grade-60 voters; no roll-call votes')
        else:
            expected = [dict(week=str(week), studentId=r['studentId'], leave=str(r['leave']).lower()) for r in snapshot['absences']]
            check(rows == expected, f'w{week}/{kind}: every absence/leave')
        exports_checked.append(dict(week=week, kind=kind, rows=len(rows), sha256=hashlib.sha256(raw).hexdigest()))


for file in sorted(out.glob('week-*-snapshot.json')):
    snapshot = load(file)
    week = snapshot['week']
    submissions = snapshot['submissions']
    grades = snapshot['reviewerGrades']
    initial = snapshot['initialReviewerGrades']
    presenters = snapshot['presenterGrades']
    participating = [r['presenterId'] for r in presenters if r['grade'] not in (0, None)]
    check(len(submissions) == 200 and len({r['reviewerId'] for r in submissions}) == 200, f'w{week}: 200 unique submissions')
    check(len(grades) == 200 and len({r['reviewerId'] for r in grades}) == 200, f'w{week}: 200 unique grade rows')
    check(all(r['submissionDateTime'].endswith('+08:00') for r in submissions), f'w{week}: UTC+8 saves')
    if week in (1, 2, 3):
        check(all((r['bestPresenterId'], r['worstPresenterId']) == (('116552002', '116552001') if int(r['reviewerId'][-3:]) > 196 else ('116552001', '116552002')) for r in submissions), f'w{week}: every persisted choice matches seeded intent')
    if week in (2, 3):
        marker = 'replacement-50' if week == 2 else 'replacement-100'
        check(all(r['comment'] == f'T16 {marker} {r["reviewerId"]} 回饋：清楚的說明，"例子"\n第二行' for r in submissions), f'w{week}: latest acknowledged replacement content')
    if len(participating) >= 2:
        ratings = {r['reviewerId']: {p: 'A' if p == r['bestPresenterId'] else 'C' if p == r['worstPresenterId'] else 'B'
                                   for p in participating} for r in submissions}
        expected = {r['reviewer_id']: r for r in reference.score_record(ratings, participating, .25)}
        for g in initial:
            e = expected[g['reviewerId']]
            support_errors.extend([abs(g['supportA'] - e['S_A']), abs(g['supportC'] - e['S_C'])])
            check(g['grade'] == (60 if e['L'] <= .3815 else 100), f'w{week}: Python grade {g["reviewerId"]}')
        contributing = {r['reviewerId'] for r in grades if r['grade'] == 100}
        raw = {p: sum(100 if r['bestPresenterId'] == p else 70 if r['worstPresenterId'] == p else 85
                      for r in submissions if r['reviewerId'] in contributing) / len(contributing) for p in participating}
        shift = max(0, 90 - max(raw.values()))
        check(all(abs(g['grade'] - raw[g['presenterId']] - shift) < 1e-12 for g in presenters), f'w{week}: independent grade-100 weighted mean + common shift')
        if week == 5:
            check(shift > 0 and abs(max(g['grade'] for g in presenters) - 90) < 1e-12, 'balanced 200-reviewer cohort: positive shared shift to 90')
        if week in (1, 2, 3):
            check(Counter(g['grade'] for g in initial) == {100: 196, 60: 4}, f'w{week}: four reversed ballots detected')
            check(Counter(g['grade'] for g in grades) == {100: 197, 60: 3}, f'w{week}: exactly one eligible override retained')
            for before, after in zip(initial, grades):
                check(before['supportA'] == after['supportA'] and before['supportC'] == after['supportC'], f'w{week}: override preserves support {after["reviewerId"]}')
        oracle.append(dict(week=week, reviewers=200, presenters=len(participating), contributing=len(contributing), shift=shift, rawPresenterGrades=raw))
    else:
        check(all(g['grade'] == 100 and g['supportA'] is None and g['supportC'] is None for g in grades), f'w{week}: 200 roll-call attendees get 100 with NULL supports')
        check([g['grade'] for g in presenters] == [100, 0, None], f'w{week}: presenter present/unexcused/leave = 100/0/NULL')
    check(all(g['gradeDisplay'] == (None if g['grade'] is None else grade_text(g['grade'])) for g in grades + presenters), f'w{week}: API display uses half-up one decimal')
    compare_exports(snapshot)

for file in sorted(out.glob('week-*-attendance.json')):
    snapshot = load(file)
    week = snapshot['week']
    expected = {f'116502{i:03}': (None if week == 6 and i == 200 else 75 if week == 6 and i in (198, 199) else 0 if week == 7 and i in (198, 199) else 100) for i in range(1, 201)}
    check(len(snapshot['reviewerGrades']) == 200 and all(g['grade'] == expected[g['reviewerId']] and g['supportA'] is None and g['supportC'] is None for g in snapshot['reviewerGrades']), f'w{week}: every direct attendance grade and NULL support')
    # These exports also require API snapshots for exact comparisons.
    extra = out / f'week-{week}-attendance-detail.json'
    if extra.exists():
        snapshot.update(load(extra))
        compare_exports(snapshot)
    elif not args.available:
        check(False, f'w{week}: attendance detail evidence present')

check(not support_errors or max(support_errors) < 1e-12, 'all Python/Java support errors below 1e-12')
check(args.reference.read_bytes() == reference_before, 'external Python reference unchanged')
phase_results = []
latency_checks = []
resource_summary = []
status_counts = Counter()
for phase in ('prepare', 'soak', 'recovery', 'finish'):
    file = out / f'{phase}-results.json'
    if not file.exists():
        if not args.available:
            check(False, f'{phase}: result exists')
        continue
    result = load(file)
    check(result['passed'], f'{phase}: harness assertions passed')
    requests = load(out / f'{phase}-requests.json')
    status_counts.update(str(r['status']) for r in requests)
    check(len(requests) == result['requests'] and all(not r['error'] for r in requests), f'{phase}: complete request/error accounting')
    for group, metrics in result['summary'].items():
        subset = [r for r in requests if r['group'] == group]
        timings = sorted(r['ms'] for r in subset)
        check(len(timings) == metrics['requests'] and all(math.isfinite(t) and t >= 0 for t in timings), f'{phase}/{group}: every timing accounted for')
        check(all(abs(metrics[key] - timings[math.ceil(len(timings) * quantile) - 1]) < 1e-6
                  for key, quantile in (('p50Ms', .5), ('p95Ms', .95), ('p99Ms', .99))), f'{phase}/{group}: independently recomputed percentiles')
        route = subset[0]['route']
        budget = (5000, 10000) if group.startswith('login-') else (2000, 5000) if ('/context' in route or '/submission' in route) and group not in ('setup', 'negative-expected', 'readback') else None
        if budget:
            passed = metrics['p95Ms'] <= budget[0] and metrics['p99Ms'] <= budget[1]
            check(passed, f'{phase}/{group}: p95/p99 latency targets')
            latency_checks.append(dict(phase=phase, group=group, **metrics, actualPeakInflight=peak_concurrency(subset), targetP95Ms=budget[0], targetP99Ms=budget[1], passed=passed))
        if any(x in route for x in ('/conclude', '/recalculate', '/exports/')):
            check(metrics['maxMs'] <= 10000, f'{phase}/{group}: admin operation <=10s')
    resources = load(out / f'{phase}-resources.json')
    check(all('error' not in s for s in resources), f'{phase}: resource samples complete')
    rss = []
    connections = []
    for s in resources:
        if 'process' in s:
            match = re.search(r'VmRSS:\s+(\d+) kB', s['process'])
            if match:
                rss.append(int(match[1]) / 1024)
            connections.append(s['database']['connections'])
            check(not re.search(r'oom(?:_kill)? [1-9]', s['process']), f'{phase}: no cgroup OOM')
    # Same-identity retries intentionally serialize on a reviewer lock. A transient
    # sampled wait is valid; require it to clear, rather than declaring any wait a leak.
    check(not resources or resources[-1].get('database', {}).get('waiting') == 0, f'{phase}: no lock wait remains after workload')
    resource_summary.append(dict(phase=phase, samples=len(resources), rssMinMiB=min(rss) if rss else None,
                                 rssMaxMiB=max(rss) if rss else None, rssFirstMiB=rss[0] if rss else None,
                                 rssLastMiB=rss[-1] if rss else None, dbConnectionsMax=max(connections) if connections else None,
                                 sampledLockWaitMax=max((s.get('database', {}).get('waiting', 0) for s in resources), default=0)))
    phase_results.append(result)
    if phase == 'soak':
        total = sum(r['group'] in ('soak-save', 'soak-context') for r in requests)
        check(result['elapsedSeconds'] >= 900 and total >= 59000, '15-minute soak sustained approximately 66.7 requests/second')
        saves = Counter(r['actor'] for r in requests if r['group'] == 'soak-save')
        saved = load(out / 'post-soak-retained-submissions.json')['items'] if (out / 'post-soak-retained-submissions.json').exists() else []
        check(len(saved) == 200 and len(saves) == 200, 'all 200 soak identities saved and have retained read-back')
        for row in saved:
            i = int(row['reviewerId'][-3:])
            n = (-i) % 4 + 4 * (saves[row['reviewerId']] - 1)
            comment = f'T16 soak-{n} {row["reviewerId"]} 回饋：清楚的說明，"例子"\n第二行'
            check(row['comment'] == comment, f'soak final acknowledged content {row["reviewerId"]}')
    if phase == 'recovery':
        check(result['elapsedSeconds'] >= 300, 'five-minute recovery observation completed')

# Record steady-state and recovery behavior separately from cold-start/thread/heap
# expansion. A finite soak cannot prove the absence of every possible memory leak.
gc_text = '\n'.join(file.read_text(encoding='utf-8') for file in sorted(out.glob('gc.log*')))
gc_pauses = [(float(uptime), int(before), int(after), int(heap), float(ms))
             for uptime, before, after, heap, ms in re.findall(
                 r'\[(\d+\.\d+)s\].*?Pause Young[^\n]*? (\d+)M->(\d+)M\((\d+)M\) ([\d.]+)ms', gc_text)]
gc_summary = dict(youngCollections=len(gc_pauses), maxPauseMs=max((g[4] for g in gc_pauses), default=0),
                  firstAfterGcMiB=gc_pauses[0][2] if gc_pauses else None,
                  lastAfterGcMiB=gc_pauses[-1][2] if gc_pauses else None,
                  lastTenAfterGcMiB=[g[2] for g in gc_pauses[-10:]],
                  fullGcEvents=len(re.findall(r'Pause Full', gc_text)),
                  allocationFailure='OutOfMemoryError' in gc_text or 'to-space exhausted' in gc_text)
if not args.available:
    check(bool(gc_pauses) and not gc_summary['allocationFailure'], 'GC telemetry present without allocation failure')
    # Compare medians of late steady-state windows; tolerate 16MiB normal variation.
    if len(gc_pauses) >= 30:
        mid = len(gc_pauses) // 2
        earlier = statistics.median(g[2] for g in gc_pauses[mid-5:mid+5])
        later = statistics.median(g[2] for g in gc_pauses[-10:])
        gc_summary.update(steadyMedianAfterGcMiB=earlier, finalMedianAfterGcMiB=later)
        check(later <= earlier + 16, 'after-GC live heap does not grow materially through steady load')

if not args.available:
    check(len(exports_checked) == 35, 'all 35 CSV exports parsed and reconciled')
    check(len(oracle) == 4, '2/3/4-presenter plus balanced 200-reviewer Python cohorts checked')
    browser = load(out / 'browser-evidence.json')
    check(browser['passed'] and browser['duringSoak'], 'real browser draft/save/server restoration verified during load')
    db = load(out / 'database-final.json')
    check(db['reviewers'] == 200 and db['students'] == 204, 'database: 200 reviewers and four in-service presenters retained')
    check(db['duplicateSubmissions'] == 0 and db['duplicateGrades'] == 0, 'database: no duplicate weekly submissions or grades')
    check(db['deadlocks'] == 0, 'database: zero deadlocks across the complete run')
    check(db['qualification'] == {'true': 198, 'false': 2}, 'database: two disqualified identities retained')
    expected_counts = {'1': 200, '2': 200, '3': 200, '4': 200, '5': 200, '6': 197, '7': 198}
    check(db['submissionCounts'] == expected_counts and db['gradeCounts'] == {str(i): 200 for i in range(1, 8)}, 'database: exact submission and grade counts for all weeks')
    check(len(db['reviewerGrades']) == 1400, 'database: all 1,400 persisted reviewer grades available')
    for row in db['reviewerGrades']:
        file = out / (f'week-{row["week"]}-snapshot.json' if row['week'] < 6 else f'week-{row["week"]}-attendance.json')
        api = next(g for g in load(file)['reviewerGrades'] if g['reviewerId'] == row['reviewerId'])
        check(all(row[k] == api[k] for k in ('grade', 'supportA', 'supportC')), f'database/API grade equality {row["week"]}/{row["reviewerId"]}')
    environment = load(runtime / 'environment.json')
    final_runtime = load(out / 'runtime-final.json')
    check(final_runtime['restartCount'] == 0 and final_runtime['applicationState']['Running'] and not final_runtime['applicationState']['OOMKilled'], 'application remained running with no restart or OOM')
    check(bool(re.fullmatch(r'[0-9a-f]{64}', final_runtime['jarSha256'])), 'tested packaged JAR fingerprint recorded')
    private_hash = hashlib.sha256((repo / 'apps/SE-form-backend/application.yaml').read_bytes()).hexdigest()
    check(private_hash.upper() == environment['privateConfigurationSha256'], 'private application.yaml SHA-256 unchanged')
    log = (out / 'logs/se-vote.log').read_text(encoding='utf-8')
    check(not re.search(r'\bERROR\b', log), 'no unexpected backend ERROR events')
    check(all(secret not in log for secret in ('t16-local-admin-only', 't16-local-database-only', 'T16 soak-', 'T16 browser draft')), 'logs omit synthetic passwords and raw comments')
    check(not re.search(r'eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+', log), 'logs omit JWTs')

result = dict(passed=all(c['passed'] for c in checks), finalAcceptance=not args.available,
              checks=len(checks), failures=[c for c in checks if not c['passed']],
              referenceSha256=hashlib.sha256(reference_before).hexdigest(),
              pythonVersion=sys.version.split()[0], maxSupportError=max(support_errors, default=0),
              totalRequests=sum(r['requests'] for r in phase_results), httpStatusCounts=dict(status_counts),
              oracleCohorts=oracle, csvExports=exports_checked, latency=latency_checks,
              resources=resource_summary, garbageCollection=gc_summary, phases=phase_results)
target = out / ('interim-verification.json' if args.available else 'verification-results.json')
target.write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(json.dumps(dict(passed=result['passed'], finalAcceptance=result['finalAcceptance'], checks=len(checks),
                      maxSupportError=result['maxSupportError'], csvExports=len(exports_checked), failures=result['failures']), indent=2))
sys.exit(0 if result['passed'] else 1)
