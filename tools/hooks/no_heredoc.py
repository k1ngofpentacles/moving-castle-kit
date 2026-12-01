"""PreToolUse hook (Bash): refuse shell heredocs.

Optional. On Windows Git Bash, heredocs that contain quotes fail or hang, and agents keep reaching for them. The
refusal message carries the fix. A prose rule alone did not stop it: put the rule in each agent definition as well.
Wire it in `.claude/settings.json` (see settings.example.json). MIT licence.
"""
import json
import re
import sys

try:
    data = json.load(sys.stdin)
except Exception:
    sys.exit(0)
cmd = (data.get('tool_input') or {}).get('command') or ''
# A heredoc operator: << or <<- followed by an optional quote and a word. Ignores here-strings (<<<).
if re.search(r'(?<!<)<<-?\s*[\'"]?[A-Za-z_]', cmd):
    print(json.dumps({'hookSpecificOutput': {
        'hookEventName': 'PreToolUse',
        'permissionDecision': 'deny',
        'permissionDecisionReason': (
            'Heredocs are blocked here. Read a file with the Read tool, change it with Edit, create files (including '
            'scripts) with Write, then run the script by path.'),
    }}))
sys.exit(0)
