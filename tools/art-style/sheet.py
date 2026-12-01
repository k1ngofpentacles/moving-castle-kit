"""Review sheet: your sprites beside reference sprites of the same kind, enlarged.

    python -I tools/art-style/sheet.py <out.png> <ours.png> [...] --ref FOLDER-OR-JAR --names name,name
                                       [--beside <other.png>,...] [--cell 96]

Row 1 = yours, row 2 = the named reference textures (--ref is a folder, or a jar whose assets/*/textures/item/ is
searched; default artStyle.reference in workspace.config.json; --names are file names without extension, and a name
that matches nothing prints the close matches), row 3 = --beside: any other images (sprites of yours that this one will
sit next to). Reference files are unpacked into a temporary folder only to be drawn on the sheet, then deleted. The
sheet shows other people's art: keep it local, never publish it.
Compare at a glance: does yours read as the same family (outline weight, tone count, lighting, how much of the cell it
fills), and does it read as what it is?"""
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import styleconfig  # noqa: E402


def option(argv, name):
    if name in argv:
        i = argv.index(name)
        v = argv[i + 1]
        del argv[i:i + 2]
        return v
    return None


def main():
    argv = sys.argv[1:]
    cell = option(argv, '--cell') or '96'
    beside = [os.path.abspath(b) for b in (option(argv, '--beside') or '').split(',') if b]
    names = [n for n in (option(argv, '--names') or '').split(',') if n]
    ref = option(argv, '--ref') or styleconfig.load()['reference']
    if len(argv) < 2:
        sys.exit(__doc__)
    out, ours = os.path.abspath(argv[0]), [os.path.abspath(a) for a in argv[1:]]
    work = tempfile.mkdtemp(prefix='art-sheet-')
    try:
        ref_files = []
        if names:
            if not ref or not os.path.exists(ref):
                sys.exit('--names needs --ref FOLDER-OR-JAR (or artStyle.reference in workspace.config.json)')
            if os.path.isdir(ref):
                found = {}
                for dp, _, fns in os.walk(ref):
                    for fn in fns:
                        if fn.lower().endswith('.png'):
                            found[os.path.splitext(fn)[0]] = os.path.join(dp, fn)
                get = lambda n: open(found[n], 'rb').read()
            else:
                z = zipfile.ZipFile(ref)
                found = {os.path.splitext(os.path.basename(n))[0]: n for n in z.namelist()
                         if '/textures/item/' in n and n.endswith('.png')}
                get = lambda n: z.read(found[n])
            for n in names:
                if n not in found:
                    print(f'no reference texture "{n}"; close: ' + ', '.join(sorted(k for k in found if n[:4] in k)[:12]))
                    continue
                dst = os.path.join(work, 'ref_' + n + '.png')
                with open(dst, 'wb') as f:
                    f.write(get(n))
                ref_files.append(dst)
        lst = os.path.join(work, 'sheet.txt')
        with open(lst, 'w', encoding='utf-8') as f:
            f.write('|'.join(ours) + '\n')
            if ref_files:
                f.write('|'.join(ref_files) + '\n')
            if beside:
                f.write('|'.join(beside) + '\n')
        ps1 = os.path.join(os.path.dirname(HERE), 'asset-audit', 'sheet.ps1')
        subprocess.run(['powershell', '-ExecutionPolicy', 'Bypass', '-File', ps1, lst, out, '-Cell', cell], check=True)
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    main()
