#!/usr/bin/env python3
"""Report whether pinned upstream submodules are behind their tracking branches."""
import json, subprocess
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
data = json.loads((ROOT / 'upstream' / 'upstreams.json').read_text(encoding='utf-8'))
rows = []
for item in data['sources']:
    result = subprocess.run(['git','ls-remote',item['url'],f"refs/heads/{item['tracking_branch']}"],text=True,capture_output=True,check=True).stdout.strip()
    latest = result.split()[0] if result else 'NOT_FOUND'
    pinned = item['pinned_commit']
    status = 'UP_TO_DATE' if latest == pinned else 'UPDATE_AVAILABLE'
    rows.append((item['name'],pinned,latest,status))
lines = ['# Upstream update report','','| Source | Pinned commit | Latest branch commit | Status |','|---|---|---|---|']
for name,pinned,latest,status in rows: lines.append(f'| {name} | `{pinned[:12]}` | `{latest[:12]}` | **{status}** |')
lines += ['', 'This report detects upstream commits only; it does not update submodules or import source code.', 'Review licenses and changelogs before running the manual sync workflow.']
report = '\n'.join(lines) + '\n'
(ROOT / 'upstream-update-report.md').write_text(report,encoding='utf-8')
print(report)
