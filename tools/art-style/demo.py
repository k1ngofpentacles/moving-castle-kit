"""Kit demo and self-check: draws three test sprites and prints their lint.

    python -I tools/art-style/demo.py [--out DIR] [--profile profile.json]
Writes into a temporary folder unless --out is given (it prints where). Needs a style profile for the lint step
(build_profile.py); without one the sprites are still drawn and the lint step says how to build a profile."""
import os
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from artkit import Sprite, tone  # noqa: E402

argv = sys.argv[1:]
OUT = None
extra = []
if '--out' in argv:
    i = argv.index('--out'); OUT = os.path.abspath(argv[i + 1]); del argv[i:i + 2]
if '--profile' in argv:
    i = argv.index('--profile'); extra = ['--profile', os.path.abspath(argv[i + 1])]; del argv[i:i + 2]
OUT = OUT or tempfile.mkdtemp(prefix='art-demo-')

# a clay figurine, three-quarter: head, brass collar, body, legs
golem = Sprite([
    '................',
    '.....cccccc.....',
    '....cccccccc....',
    '....cccccccc....',
    '....cccccccc....',
    '.....bbbbbb.....',
    '..cccccccccccc..',
    '.cccccccccccccc.',
    '.ccc.cccccc.ccc.',
    '.ccc.cccccc.ccc.',
    '.cc..cccccc..cc.',
    '.....cccccc.....',
    '.....ccc.ccc....',
    '.....ccc.ccc....',
    '....cccc.cccc...',
    '................',
], {'c': 'clay', 'b': 'brass'}, seed=3)
golem.details([
    '................',
    '................',
    '................',
    '.....ee..ee.....',
], {'e': tone('ember', 5)})
golem.detail(7, 8, tone('clay', 1)).detail(8, 9, tone('clay', 1))
golem.save(os.path.join(OUT, 'kit_figurine.png'))

# a foil-wrapped chocolate bar on the held-item diagonal (bottom-left to top-right), foil torn back at the top
bar = Sprite([
    '................',
    '..........hh....',
    '.........hhhh...',
    '........hhhhhh..',
    '.......hhhhhhh..',
    '......ffhhhhh...',
    '.....ffffhhh....',
    '....ffffffh.....',
    '...ffffffff.....',
    '..ffffffff......',
    '..fffffff.......',
    '..ffffff........',
    '...ffff.........',
    '....ff..........',
    '................',
    '................',
], {'h': 'chocolate', 'f': 'foil'}, seed=5)
for x, y in ((10, 3), (12, 3), (9, 4), (11, 5)):
    bar.detail(x, y, tone('chocolate', 1))
bar.save(os.path.join(OUT, 'kit_chocolate_bar.png'))

# a round stone keystone with a brass inlay cross
key = Sprite([
    '................',
    '.....ssssss.....',
    '...ssssssssss...',
    '..sssssbbsssss..',
    '..sssssbbsssss..',
    '.ssssssbbssssss.',
    '.ssssssbbssssss.',
    '.ssbbbbbbbbbbss.',
    '.ssbbbbbbbbbbss.',
    '.ssssssbbssssss.',
    '.ssssssbbssssss.',
    '..sssssbbsssss..',
    '..sssssbbsssss..',
    '...ssssssssss...',
    '.....ssssss.....',
    '................',
], {'s': 'stone', 'b': 'brass'}, seed=9)
key.save(os.path.join(OUT, 'kit_keystone.png'))

print('sprites written to', OUT)
files = [os.path.join(OUT, n) for n in ('kit_figurine.png', 'kit_chocolate_bar.png', 'kit_keystone.png')]
sys.exit(subprocess.run([sys.executable, '-I', os.path.join(HERE, 'lint.py'), *files, '--all', *extra]).returncode)
