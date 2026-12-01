"""The artStyle section of the kit's workspace.config.json (standard library only).

  "artStyle": {
    "profile":  "tools/art-style/profile.json",   # written by build_profile.py, read by lint.py
    "baseline": "tools/art-style/baseline.json",  # sprites that predate the lint (lint.py --write-baseline)
    "reference": ""                               # default folder or jar for sheet.py --ref
  }

Relative paths are relative to the kit folder; %VAR% and ~ are expanded.
"""
import json
import os
import sys

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(os.path.dirname(HERE), 'pack-test'))
import kitconfig  # noqa: E402

DEFAULTS = {'profile': 'tools/art-style/profile.json', 'baseline': 'tools/art-style/baseline.json', 'reference': ''}


def load():
    raw = {}
    for name in ('workspace.config.json', 'workspace.config.example.json'):
        path = os.path.join(kitconfig.KIT, name)
        if os.path.exists(path):
            with open(path, encoding='utf-8') as f:
                raw = json.load(f)
            break
    cfg = dict(DEFAULTS)
    cfg.update(raw.get('artStyle', {}))
    return {k: kitconfig.resolve(v) for k, v in cfg.items()}
