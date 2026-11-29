#!/usr/bin/env python3
"""Validate registered upstream submodules and their pinned commit metadata."""
import json, subprocess, sys
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / 'upstream' / 'upstreams.json'
GITMODULES = ROOT / '.gitmodules'
def run(args):
    return subprocess.run(args, cwd=ROOT, check=True, text=True, capture_output=True).stdout.strip()
def main():
    data = json.loads(MANIFEST.read_text(encoding='utf-8'))
    if not GITMODULES.is_file(): raise SystemExit('Missing .gitmodules')
    names = run(['git','config','-f',str(GITMODULES),'--name-only','--get-regexp',r'^submodule\..*\.path$']).splitlines()
    for item in data['sources']:
        path, url, branch = item['path'], item['url'], item['tracking_branch']
        expected = item['pinned_commit']
        section = None
        for key in names:
            value = run(['git','config','-f',str(GITMODULES),'--get',key])
            if value == path: section = key.rsplit('.',1)[0]; break
        if not section: raise SystemExit(f'{path}: missing .gitmodules entry')
        if run(['git','config','-f',str(GITMODULES),'--get',f'{section}.url']) != url: raise SystemExit(f'{path}: URL mismatch')
        if run(['git','config','-f',str(GITMODULES),'--get',f'{section}.branch']) != branch: raise SystemExit(f'{path}: branch mismatch')
        module = ROOT / path
        if not module.is_dir(): raise SystemExit(f'{path}: submodule not checked out; run git submodule update --init')
        actual = run(['git','-C',str(module),'rev-parse','HEAD'])
        if actual != expected: raise SystemExit(f'{path}: expected {expected}, got {actual}')
        license_file = item.get('license_file')
        if license_file:
            if not (module / license_file).is_file(): raise SystemExit(f'{path}: missing {license_file}')
            print(f"OK   {path} @ {actual[:12]} ({item['license']})")
        else:
            print(f'WARN {path}: no license detected; reference-only, do not reuse code')
    print('Upstream registry validation passed; submodules are source references, not APK linkages.')
if __name__ == '__main__':
    try: sys.exit(main())
    except subprocess.CalledProcessError as exc:
        print(exc.stderr or str(exc), file=sys.stderr); sys.exit(1)
