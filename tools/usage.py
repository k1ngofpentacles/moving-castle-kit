"""usage.py: token use per day, session and subagent, from Claude Code transcripts.

    python tools/usage.py [--project <path>] [--since YYYY-MM-DD] [--title <text>] [--agents]

Run it from the project folder (or name it with --project). Per session: calls, average and peak context per call,
first-call size, tokens processed (input + cache), output, and the app's own cost figure where the transcript has one.
`--agents` lists each session's subagents under it. Average context per call is the number to watch: cost is roughly
(context held) x (calls). Prints numbers and titles only, never transcript text. Standard library only. MIT licence.
"""
import collections
import glob
import json
import os
import sys

import re

ROOT = ''


def transcripts(project):
    """Claude Code keeps a project's transcripts under ~/.claude/projects/<its path, every non-alphanumeric as '-'>."""
    return os.path.join(os.path.expanduser('~'), '.claude', 'projects', re.sub(r'[^A-Za-z0-9]', '-', os.path.abspath(project)))


def fam(m):
    for k in ('fable', 'opus', 'sonnet', 'haiku'):
        if k in m:
            return k
    return m[:8]


def scan(path):
    r = dict(calls=0, tok=0, out=0, first=None, first_ctx=0, peak=0, model=collections.Counter(), title='', cost=None,
             heredoc=0, errors=0)
    seen = set()
    try:
        f = open(path, encoding='utf-8', errors='replace')
    except OSError:
        return r
    for line in f:
        if '"usage"' not in line and '"is_error"' not in line and '"custom-title"' not in line and '"cost-state"' not in line \
                and '"timestamp"' not in line:
            continue
        try:
            d = json.loads(line)
        except Exception:
            continue
        t = d.get('type')
        if t == 'custom-title':
            r['title'] = d.get('customTitle') or ''
        elif t == 'cost-state':
            r['cost'] = d.get('totalCostUSD')
        elif t == 'assistant':
            r['first'] = r['first'] or d.get('timestamp')
            m = d.get('message', {})
            if m.get('id') in seen or m.get('model') == '<synthetic>':
                continue
            seen.add(m.get('id'))
            u = m.get('usage') or {}
            ctx = (u.get('input_tokens') or 0) + (u.get('cache_creation_input_tokens') or 0) + (u.get('cache_read_input_tokens') or 0)
            if not ctx:
                continue
            r['calls'] += 1
            r['tok'] += ctx
            r['out'] += u.get('output_tokens') or 0
            r['first_ctx'] = r['first_ctx'] or ctx
            r['peak'] = max(r['peak'], ctx)
            r['model'][fam(m.get('model') or '?')] += 1
        elif t == 'user':
            c = d.get('message', {}).get('content')
            if isinstance(c, list):
                for b in c:
                    if isinstance(b, dict) and b.get('is_error'):
                        r['errors'] += 1
                        cc = b.get('content')
                        txt = cc if isinstance(cc, str) else ' '.join(x.get('text', '') for x in (cc or []) if isinstance(x, dict))
                        if 'eredoc' in txt:
                            r['heredoc'] += 1
    f.close()
    return r


def row(label, r):
    if not r['calls']:
        return None
    mdl = max(r['model'], key=r['model'].get)
    return '%-16s %-6s %5d calls  avg %4dk  peak %4dk  first %3dk  %7.1fM tok  out %5.0fk  %s%s  %s' % (
        (r['first'] or '')[:16], mdl, r['calls'], r['tok'] / r['calls'] / 1000, r['peak'] / 1000, r['first_ctx'] / 1000,
        r['tok'] / 1e6, r['out'] / 1000, ('$%-5.0f' % r['cost']) if r['cost'] else '      ',
        (' heredoc %d' % r['heredoc']) if r['heredoc'] else '', label[:60])


def main():
    global ROOT
    a = sys.argv[1:]
    ROOT = transcripts(a[a.index('--project') + 1] if '--project' in a else os.getcwd())
    if not os.path.isdir(ROOT):
        sys.exit('no transcripts at ' + ROOT)
    since = a[a.index('--since') + 1] if '--since' in a else ''
    title = a[a.index('--title') + 1].lower() if '--title' in a else ''
    agents = '--agents' in a
    day = collections.defaultdict(lambda: collections.defaultdict(lambda: [0, 0, 0, 0]))  # day -> family -> calls, tok, out, heredoc
    rows = []
    for p in glob.glob(os.path.join(ROOT, '*.jsonl')):
        s = scan(p)
        if not s['calls'] or (s['first'] or '')[:10] < since:
            continue
        sid = os.path.basename(p)[:-6]
        subs = []
        for q in glob.glob(os.path.join(ROOT, sid, 'subagents', '*.jsonl')):
            x = scan(q)
            if x['calls']:
                desc = ''
                try:
                    desc = json.load(open(q[:-6] + '.meta.json', encoding='utf-8')).get('description', '')
                except Exception:
                    pass
                subs.append((desc, x))
        if title and title not in s['title'].lower():
            continue
        rows.append((s['first'], s, subs))
        for r in [s] + [x for _, x in subs]:
            d = (r['first'] or '')[:10]
            f = max(r['model'], key=r['model'].get)
            v = day[d][f]
            v[0] += r['calls']; v[1] += r['tok']; v[2] += r['out']; v[3] += r['heredoc']
    for _, s, subs in sorted(rows, key=lambda x: x[0] or ''):
        print(row(s['title'] or '(untitled)', s))
        if agents:
            for desc, x in sorted(subs, key=lambda y: y[1]['first'] or ''):
                print('   ' + row('  ' + desc, x))
    print('\nPer day (calls, average context per call, tokens processed, heredoc blocks):')
    for d in sorted(day):
        parts = ['%s %d calls avg %dk %.0fM' % (f, v[0], v[1] / v[0] / 1000, v[1] / 1e6) for f, v in sorted(day[d].items()) if v[0]]
        print('%s  %s  | heredoc %d' % (d, ' | '.join(parts), sum(v[3] for v in day[d].values())))


if __name__ == '__main__':
    main()
