"""ctx.py: a keyed context store for LLM coding agents.

Your Markdown records and your source tree stay where they are. A key names one file, one section of a file, or one
class or member, and `get` prints exactly that, so an agent fetches what it needs in one call instead of reading whole
files. Documents are read live (an entry can never be stale); only the class-name index is cached (`.ctx-cache/`).
Namespaces are declared in `ctx.config.json` at the project root.

    python tools/ctx/ctx.py get <key> [<key> ...] [--full]
    python tools/ctx/ctx.py find <term> [--ns <namespace>]
    python tools/ctx/ctx.py keys <key>                 # the section keys inside one document
    python tools/ctx/ctx.py pack <brief.md>            # brief + every key it names -> <brief>.packet.md
    python tools/ctx/ctx.py put <key> <file>           # replace (or add) one section from a file
    python tools/ctx/ctx.py queue list|next|add|claim|done|block ...
    python tools/ctx/ctx.py index                      # rebuild the class index

Keys: `<namespace>:<name>[#<section>]`, `rule:<name>[#<section>]`, `src:<alias>:<Class>[.<member>]`.
Member lookup follows braces, so it suits Java, Kotlin, C#, JavaScript and similar; for other languages ask for the
class and read by line. Standard library only. MIT licence.
"""
import glob
import json
import os
import re
import sys
import time

BIG = 12000  # characters: above this, `get` prints the section list unless --full


def find_root():
    d = os.getcwd()
    while True:
        if os.path.exists(os.path.join(d, 'ctx.config.json')):
            return d
        up = os.path.dirname(d)
        if up == d:
            sys.exit('ctx.py: no ctx.config.json in this folder or any parent')
        d = up


ROOT = find_root()
CFG = json.load(open(os.path.join(ROOT, 'ctx.config.json'), encoding='utf-8'))
# namespace -> path pattern ({} is the name); a namespace with no {} is one document whose sections are the names
DOCS = CFG.get('docs', {})
RULES = CFG.get('rules', {})  # rule:<name> -> one file
DEFAULT_SECTION = CFG.get('default_section', {})  # e.g. {"state": "state"}: state:<x> means that file's State section
SRC = os.path.join(ROOT, CFG.get('source_root', 'src'))
MODS = CFG.get('sources', {})  # src:<alias>: -> folder under source_root (any other alias matches a folder by prefix)
SHORT = CFG.get('source_shortcuts', {})  # e.g. {"host": "framework"}: host:<Class> means src:framework:<Class>
SRC_NS = ('src',) + tuple(SHORT)
EXT = CFG.get('source_ext', '.java')
CACHE = os.path.join(ROOT, '.ctx-cache', 'classes.json')
QUEUE = os.path.join(ROOT, CFG.get('queue', 'docs/queue.json'))
KEY_RE = re.compile(r'(?<![\w/])((?:' + '|'.join(list(DOCS) + ['rule'] + list(SRC_NS)) + r'):[A-Za-z0-9_.\-]+(?::[A-Za-z0-9_.$\-]+)?(?:#[A-Za-z0-9_\-]+)?)')


def rel(p):
    return os.path.relpath(p, ROOT).replace('\\', '/')


def slug(text):
    text = re.sub(r'\([^)]*\)', '', text)
    text = re.sub(r'`', '', text).lower()
    return re.sub(r'[^a-z0-9]+', '-', text).strip('-')[:60].strip('-')


def sections(lines):
    """[(slug, level, start, end, heading)] with end exclusive; headings inside code fences are skipped."""
    heads, fence = [], False
    for i, ln in enumerate(lines):
        if ln.lstrip().startswith('```'):
            fence = not fence
        m = None if fence else re.match(r'(#{1,6})\s+(.*\S)', ln)
        if m:
            heads.append([slug(m.group(2)), len(m.group(1)), i, None, m.group(2)])
    seen = {}
    for n, h in enumerate(heads):
        end = len(lines)
        for g in heads[n + 1:]:
            if g[1] <= h[1]:
                end = g[2]
                break
        h[3] = end
        seen[h[0]] = seen.get(h[0], 0) + 1
        if seen[h[0]] > 1:
            h[0] = '%s-%d' % (h[0], seen[h[0]])
    return [tuple(h) for h in heads]


def read(path):
    with open(path, encoding='utf-8', errors='replace') as f:
        return f.read().split('\n')


def doc_target(key):
    """key -> (path, section or None). Raises KeyError with a message."""
    ns, _, rest = key.partition(':')
    name, _, sec = rest.partition('#')
    if ns == 'rule':
        if name not in RULES:
            raise KeyError('unknown rule "%s"; rules: %s' % (name, ', '.join(sorted(RULES))))
        return os.path.join(ROOT, RULES[name]), sec or None
    if ns not in DOCS:
        raise KeyError('unknown namespace "%s"; namespaces: %s, rule, src' % (ns, ', '.join(sorted(DOCS))))
    pat = DOCS[ns]
    if '{}' not in pat:
        return os.path.join(ROOT, pat), (name or None)
    return os.path.join(ROOT, pat.format(name)), (sec or DEFAULT_SECTION.get(ns))


def find_section(secs, want):
    for s in secs:
        if s[0] == want:
            return s
    hits = [s for s in secs if s[0].startswith(want)] or [s for s in secs if want in s[0]]
    return hits[0] if len(hits) == 1 else None


def get_doc(key, full):
    path, sec = doc_target(key)
    if not os.path.exists(path):
        near = [rel(p) for p in glob.glob(os.path.join(os.path.dirname(path), '*'))][:40]
        return '== %s: NO SUCH FILE %s\n   in that folder: %s' % (key, rel(path), ', '.join(os.path.basename(n) for n in near))
    lines = read(path)
    secs = sections(lines)
    if sec:
        s = find_section(secs, sec)
        if not s:
            return '== %s: no section "%s" in %s\n   sections: %s' % (key, sec, rel(path), ', '.join(x[0] for x in secs))
        a, b = s[2], s[3]
    else:
        a, b = 0, len(lines)
    body = '\n'.join(lines[a:b]).rstrip()
    head = '== %s (%s:%d-%d, %d chars)' % (key, rel(path), a + 1, b, len(body))
    if len(body) > BIG and not full:
        inner = [x for x in secs if a <= x[2] < b and not (sec and x[2] == a)]
        if inner:
            base = key if '{}' in DOCS.get(key.split(':')[0], '{}') and '#' not in key else None
            listing = '\n'.join('   %s%s  (%d chars)  %s' % (
                (base + '#' if base else key.split(':')[0] + ':'), x[0], len('\n'.join(lines[x[2]:x[3]])), x[4][:70]) for x in inner)
            return head + '\n   LARGE: ask for a section, or add --full. Sections:\n' + listing
    return head + '\n' + body


# ---------- source tree ----------
def mod_dir(alias):
    src = SRC
    if alias in MODS:
        return MODS[alias]
    for d in sorted(os.listdir(src)) if os.path.isdir(src) else []:
        if d.lower().startswith(alias.lower()) and os.path.isdir(os.path.join(src, d)):
            return d
    raise KeyError('unknown source alias "%s"; aliases: %s (or a folder-name prefix under the source root)' % (alias, ', '.join(sorted(MODS))))


def build_classes(only=None):
    src = SRC
    idx = {}
    if os.path.exists(CACHE):
        try:
            idx = json.load(open(CACHE, encoding='utf-8'))
        except Exception:
            idx = {}
    dirs = [only] if only else [d for d in (os.listdir(src) if os.path.isdir(src) else []) if os.path.isdir(os.path.join(src, d))]
    for d in dirs:
        m = {}
        for base, _, files in os.walk(os.path.join(src, d)):
            for f in files:
                if f.endswith(EXT):
                    m.setdefault(f[:-len(EXT)], []).append(os.path.relpath(os.path.join(base, f), os.path.join(src, d)).replace('\\', '/'))
        idx[d] = m
    os.makedirs(os.path.dirname(CACHE), exist_ok=True)
    json.dump(idx, open(CACHE, 'w', encoding='utf-8'))
    return idx


def classes(d):
    idx = {}
    if os.path.exists(CACHE):
        try:
            idx = json.load(open(CACHE, encoding='utf-8'))
        except Exception:
            idx = {}
    if d not in idx:
        idx = build_classes(d)
    return idx.get(d, {})


def member_ranges(lines, member):
    out = []
    decl = re.compile(r'^\s*(?:@\w+\s+)*[\w<>\[\],\s.?]*\b' + re.escape(member) + r'\s*\([^;]*$')
    for i, ln in enumerate(lines):
        if decl.match(ln) and '=' not in ln.split(member)[0] and not ln.strip().startswith(('return', 'new ', 'if', 'for', 'while')):
            depth, j, opened = 0, i, False
            while j < len(lines):
                depth += lines[j].count('{') - lines[j].count('}')
                opened = opened or '{' in lines[j]
                if (opened and depth <= 0) or (not opened and lines[j].rstrip().endswith(';')):
                    break
                j += 1
            out.append((i, min(j + 1, i + 160)))
    return out


def get_src(key, full):
    parts = key.split(':')
    if parts[0] in SHORT:
        alias, name = SHORT[parts[0]], parts[1]
    else:
        if len(parts) < 3:
            raise KeyError('use src:<alias>:<Class>[.<member>]')
        alias, name = parts[1], parts[2]
    d = mod_dir(alias)
    cls, _, member = name.partition('.')
    paths = classes(d).get(cls)
    if not paths:
        near = sorted(c for c in classes(d) if cls.lower() in c.lower())[:25]
        return '== %s: no class "%s" in %s\n   similar: %s' % (key, cls, d, ', '.join(near))
    if len(paths) > 1:
        return '== %s: %d classes named %s in %s; Read one by path:\n%s' % (
            key, len(paths), cls, d, '\n'.join('   %s/%s' % (d, p) for p in paths))
    path = os.path.join(SRC, d, paths[0])
    lines = read(path)
    rp = rel(path)
    if not member:
        if len(lines) > 250 and not full:
            sig = [(i, ln) for i, ln in enumerate(lines) if re.match(r'^\s{0,8}(public|protected|private|static|abstract|final)\b.*[{;]\s*$', ln)]
            return '== %s (%s, %d lines)\n   LARGE: ask for a member (%s.<name>), or add --full. Declarations:\n%s' % (
                key, rp, len(lines), key, '\n'.join('%5d  %s' % (i + 1, ln.strip()[:150]) for i, ln in sig[:120]))
        return '== %s (%s:1-%d)\n%s' % (key, rp, len(lines), '\n'.join('%5d  %s' % (i + 1, ln) for i, ln in enumerate(lines)))
    rs = member_ranges(lines, member)
    if rs:
        return '\n'.join('== %s (%s:%d-%d)\n%s' % (key, rp, a + 1, b, '\n'.join('%5d  %s' % (i + 1, lines[i]) for i in range(a, b))) for a, b in rs)
    hits = [(i, ln) for i, ln in enumerate(lines) if re.search(r'\b' + re.escape(member) + r'\b', ln)][:25]
    if hits:
        return '== %s (%s, no method "%s"; lines that name it)\n%s' % (key, rp, member, '\n'.join('%5d  %s' % (i + 1, ln.rstrip()[:200]) for i, ln in hits))
    return '== %s: "%s" does not appear in %s' % (key, member, rp)


def get(key, full=False):
    try:
        if key.split(':')[0] in SRC_NS:
            return get_src(key, full)
        return get_doc(key, full)
    except KeyError as e:
        return '== %s: %s' % (key, e.args[0])


# ---------- find, keys ----------
def all_docs(ns=None):
    for n, pat in DOCS.items():
        if ns and n != ns:
            continue
        if '{}' not in pat:
            yield n, None, os.path.join(ROOT, pat)
        else:
            pre, post = pat.split('{}')
            for p in glob.glob(os.path.join(ROOT, pre + '*' + post)):
                name = rel(p)[len(pre):len(rel(p)) - len(post)]
                if '/' not in name:
                    yield n, name, p
    if not ns or ns == 'rule':
        for name, p in RULES.items():
            yield 'rule', name, os.path.join(ROOT, p)


def key_for(ns, name, sec):
    if name is None:
        return '%s:%s' % (ns, sec)
    return '%s:%s%s' % (ns, name, ('#' + sec) if sec else '')


def cmd_find(term, ns):
    t = term.lower()
    rows = []
    for n, name, path in all_docs(ns):
        if not os.path.exists(path):
            continue
        lines = read(path)
        secs = sections(lines)
        for s in secs:
            # the section's own text, up to its first sub-heading
            stop = min([x[2] for x in secs if s[2] < x[2] < s[3]] + [s[3]])
            own = '\n'.join(lines[s[2]:stop]).lower()
            c = own.count(t)
            if c:
                rows.append(((0 if t in s[4].lower() else 1), -c, key_for(n, name, s[0]), s[4][:70], c, s[3] - s[2]))
    rows.sort()
    for r in rows[:30]:
        print('%-58s %3d hit%s  %s' % (r[2], r[4], ' ' if r[4] == 1 else 's', r[3]))
    if len(rows) > 30:
        print('... %d more; narrow with --ns <namespace>' % (len(rows) - 30))
    if not ns or ns in SRC_NS:
        if os.path.exists(CACHE):
            idx = json.load(open(CACHE, encoding='utf-8'))
            inv = {v: k for k, v in MODS.items()}
            n = 0
            for d, m in sorted(idx.items()):
                for c in sorted(m):
                    if t in c.lower() and n < 25:
                        a = inv.get(d, d)
                        print('%-58s class   %s/%s' % ('src:%s:%s' % (a, c), d, m[c][0]))
                        n += 1
    if not rows:
        print('no document section names "%s"' % term)


def cmd_keys(key):
    path, sec = doc_target(key)
    ns, _, rest = key.partition(':')
    name = None if '{}' not in DOCS.get(ns, '{}') else rest.partition('#')[0]
    lines = read(path)
    for s in sections(lines):
        print('%-60s %6d chars  %s' % (key_for(ns, name, s[0]), len('\n'.join(lines[s[2]:s[3]])), ('  ' * (s[1] - 1)) + s[4][:60]))


# ---------- pack, put ----------
def cmd_pack(brief):
    text = open(brief, encoding='utf-8').read()
    keys = []
    for k in KEY_RE.findall(text):
        k = k.rstrip('.')
        if k not in keys:
            keys.append(k)
    out = [text.rstrip(), '', '---', '# Packet: the entries this brief names (built by ctx.py pack; do not edit)', '']
    total = 0
    for k in keys:
        body = get(k, full=True)
        total += len(body)
        out += [body, '']
    dest = re.sub(r'\.md$', '', brief) + '.packet.md'
    open(dest, 'w', encoding='utf-8', newline='\n').write('\n'.join(out))
    print('%s: %d keys, brief %d chars + entries %d chars' % (rel(os.path.abspath(dest)), len(keys), len(text), total))
    for k in keys:
        print('  ', k)


def cmd_put(key, src):
    if key.split(':')[0] in SRC_NS:
        sys.exit('put: sources are read-only')
    path, sec = doc_target(key)
    new = open(src, encoding='utf-8').read().rstrip('\n').split('\n')
    if not sec:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        open(path, 'w', encoding='utf-8', newline='\n').write('\n'.join(new) + '\n')
        print('wrote %s (%d lines)' % (rel(path), len(new)))
        return
    lines = read(path) if os.path.exists(path) else []
    s = find_section(sections(lines), sec)
    if not re.match(r'#{1,6}\s', new[0]):
        sys.exit('put: the file must start with the section heading line (e.g. "## Title")')
    if s:
        lines[s[2]:s[3]] = new + ['']
        what = 'replaced'
    else:
        while lines and not lines[-1].strip():
            lines.pop()
        lines += ['', ] + new + ['']
        what = 'appended'
    open(path, 'w', encoding='utf-8', newline='\n').write('\n'.join(lines).rstrip('\n') + '\n')
    print('%s section in %s; its key is %s' % (what, rel(path), key_for(key.split(':')[0], None if '{}' not in DOCS.get(key.split(':')[0], '{}') else key.split(':')[1].split('#')[0], slug(re.sub(r'^#+\s+', '', new[0])))))


# ---------- queue ----------
def q_load():
    if os.path.exists(QUEUE):
        return json.load(open(QUEUE, encoding='utf-8'))
    return {'items': []}


def q_save(q):
    tmp = QUEUE + '.tmp'
    json.dump(q, open(tmp, 'w', encoding='utf-8', newline='\n'), indent=1)
    os.replace(tmp, QUEUE)


def q_line(i):
    return '%-10s %-8s %-18s %-8s %s%s' % (i['id'], i['status'], i['module'], i['tier'], i['title'],
                                         (' [needs %s]' % ','.join(i['needs'])) if i.get('needs') else '')


def opt(args, name, default=None):
    if name in args:
        i = args.index(name)
        v = args[i + 1]
        del args[i:i + 2]
        return v
    return default


def cmd_queue(args):
    q = q_load()
    items = q['items']
    by = {i['id']: i for i in items}
    sub = args.pop(0) if args else 'list'
    if sub == 'list':
        show_all = '--all' in args
        for i in items:
            if show_all or i['status'] != 'done':
                print(q_line(i))
        if not items:
            print('queue is empty')
    elif sub == 'next':
        tier, module = opt(args, '--tier'), opt(args, '--module')
        busy = {i['module'] for i in items if i['status'] == 'claimed' and i['tier'] == 'builder'}
        for i in items:
            if i['status'] != 'open' or (tier and i['tier'] != tier) or (module and i['module'] != module):
                continue
            if any(by.get(n, {}).get('status') != 'done' for n in i.get('needs', [])):
                continue
            if i['tier'] == 'builder' and i['module'] in busy:
                continue  # one builder per module at a time
            print(json.dumps(i, indent=1))
            return
        print('NOTHING: no open item for this tier and module. Report and end your turn.')
    elif sub == 'add':
        item = {
            'module': opt(args, '--module'), 'tier': opt(args, '--tier'), 'title': opt(args, '--title'),
            'brief': opt(args, '--brief', ''), 'keys': [k for k in (opt(args, '--keys', '') or '').split(',') if k],
            'done_when': opt(args, '--done-when', ''), 'needs': [k for k in (opt(args, '--needs', '') or '').split(',') if k],
            'approved': opt(args, '--approved', ''), 'status': 'open', 'claimed_by': '', 'added': time.strftime('%Y-%m-%d %H:%M'),
        }
        if not (item['module'] and item['tier'] and item['title'] and item['approved']):
            sys.exit('queue add needs --module --tier (builder|scout|executive) --title --approved <who or decision id>')
        n = 1 + max([int(i['id'][1:]) for i in items] + [0])
        item = dict(id='q%d' % n, **item)
        items.append(item)
        q_save(q)
        print('added', q_line(item))
    elif sub in ('claim', 'done', 'block', 'open'):
        i = by.get(args[0] if args else '')
        if not i:
            sys.exit('no such item')
        if sub == 'claim':
            if i['status'] != 'open':
                sys.exit('%s is %s, not open (claimed by %s)' % (i['id'], i['status'], i.get('claimed_by')))
            i['status'], i['claimed_by'] = 'claimed', opt(args, '--by', '?')
        elif sub == 'done':
            i['status'], i['result'] = 'done', opt(args, '--result', '')
        elif sub == 'block':
            i['status'], i['result'] = 'blocked', opt(args, '--why', '')
        else:
            i['status'], i['claimed_by'] = 'open', ''
        q_save(q)
        print(q_line(i))
    else:
        sys.exit('queue list [--all] | next [--tier T] [--module M] | add ... | claim <id> --by <who> | done <id> [--result R] | block <id> --why W | open <id>')


def main():
    try:
        sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    except Exception:
        pass
    a = sys.argv[1:]
    if not a:
        sys.exit(__doc__)
    cmd, a = a[0], a[1:]
    if cmd == 'get':
        full = '--full' in a
        print('\n\n'.join(get(k, full) for k in a if k != '--full'))
    elif cmd == 'find':
        ns = opt(a, '--ns')
        cmd_find(' '.join(a), ns)
    elif cmd == 'keys':
        cmd_keys(a[0])
    elif cmd == 'pack':
        cmd_pack(a[0])
    elif cmd == 'put':
        cmd_put(a[0], a[1])
    elif cmd == 'queue':
        cmd_queue(a)
    elif cmd == 'index':
        idx = build_classes()
        print('class index: %d folders, %d classes' % (len(idx), sum(len(m) for m in idx.values())))
    else:
        sys.exit(__doc__)


if __name__ == '__main__':
    main()
