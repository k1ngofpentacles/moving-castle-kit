"""PreToolUse hook (Agent): refuse a subagent spawn that names no model.

A spawn without `model` silently inherits the caller's model, so a builder started from a session on your strongest
model runs entirely on it. An agent definition with a `model:` line already fixes this for its own type; the hook
covers every other spawn. Wire it in `.claude/settings.json` (see settings.example.json). MIT licence.
"""
import json
import sys

DEFINED = {'builder', 'scout', 'answerer'}  # agent types whose definition names a model

try:
    data = json.load(sys.stdin)
except Exception:
    sys.exit(0)
if (data.get('tool_name') or '') != 'Agent':
    sys.exit(0)
inp = data.get('tool_input') or {}
if inp.get('model') or inp.get('subagent_type') in DEFINED or inp.get('subagent_type') == 'fork':
    sys.exit(0)
print(json.dumps({'hookSpecificOutput': {
    'hookEventName': 'PreToolUse',
    'permissionDecision': 'deny',
    'permissionDecisionReason': 'Name the model for this spawn, or use a defined agent type (builder, scout, '
                                'answerer). A spawn without `model` would inherit your own model.',
}}))
sys.exit(0)
