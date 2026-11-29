#!/usr/bin/env python3
"""Refresh pinned_commit fields after git submodule update --remote."""
import json, subprocess
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
path = ROOT / 'upstream' / 'upstreams.json'
data = json.loads(path.read_text(encoding='utf-8'))
for item in data['sources']:
    module = ROOT / item['path']
    sha = subprocess.run(['git','-C',str(module),'rev-parse','HEAD'],text=True,capture_output=True,check=True).stdout.strip()
    item['pinned_commit'] = sha
    print(f"Updated {item['name']}: {sha}")
path.write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8')
