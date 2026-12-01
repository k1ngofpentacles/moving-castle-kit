"""Replay a clean clone's new commits on top of the public history, tree by tree.

  python -I tools/asset-audit/replay.py <clean-clone> <publish-clone> [keep-path ...] [--ignore PATH ...]

Use it when you have already published a history made by clean_history.py and later want to publish newer commits
without rewriting what is public. The publish clone must be on main = origin/main. The base is the newest public commit
(walking back from origin/main) whose subject is also a clean-clone commit; the two trees must be equal apart from the
keep and ignore paths. Each clean commit after the base becomes one commit in the publish clone with the same tree,
message and author; keep paths are taken from origin/main's tree (files the public history restored by hand). Nothing is
pushed.

  --ignore PATH (repeatable): a file the public history restored by hand that the project has since deleted. It is left
  out of the base check and not kept, so the replayed trees follow the clean clone.
"""
import os
import subprocess
import sys

sys.dont_write_bytecode = True


def git(repo, *a, inp=None):
    r = subprocess.run(["git", "-C", repo, *a], capture_output=True, text=True, input=inp)
    if r.returncode:
        sys.exit(f"git {' '.join(a)} failed in {repo}:\n{r.stderr}")
    return r.stdout.strip()


def tree_list(repo, rev):
    return {l.split("\t", 1)[1]: l.split()[2] for l in git(repo, "ls-tree", "-r", rev).splitlines()}


def main():
    argv, ignore = [], set()
    it = iter(sys.argv[1:])
    for x in it:
        if x == "--ignore":
            ignore.add(next(it))
        else:
            argv.append(x)
    if len(argv) < 2:
        sys.exit(__doc__)
    clean, pub, keep = argv[0], argv[1], argv[2:]
    branch = git(clean, "branch", "--show-current")
    head0 = git(pub, "rev-parse", "origin/main")
    if git(pub, "rev-parse", "HEAD") != head0:
        sys.exit("publish clone is not at origin/main")
    chain = git(clean, "log", "--first-parent", "--format=%H%x09%s", branch).splitlines()
    by_subject = {}
    for h, s in (l.split("\t", 1) for l in chain):
        by_subject.setdefault(s, h)   # newest clean commit with that subject
    ref = base = None
    for l in git(pub, "log", "--first-parent", "--format=%H%x09%s", "origin/main").splitlines()[:20]:
        h, s = l.split("\t", 1)
        if s in by_subject:
            ref, base = h, by_subject[s]
            break
    if not base:
        sys.exit("none of the last 20 public commits has a matching subject in the clean clone")
    print(f"base: public {ref[:7]} = clean {base[:7]}")
    a, b = tree_list(clean, base), tree_list(pub, ref)
    diff = {p for p in set(a) | set(b) if a.get(p) != b.get(p)} - ignore - set(keep)
    if diff:
        sys.exit(f"base trees differ: {sorted(diff)[:10]}")
    hashes = [l.split("\t", 1)[0] for l in chain]
    todo = list(reversed(hashes[:hashes.index(base)]))
    git(pub, "fetch", "-q", clean, branch)
    keepblobs = {p: tree_list(pub, head0)[p] for p in keep}
    for c in todo:
        git(pub, "read-tree", "--reset", c)
        for p, blob in keepblobs.items():
            git(pub, "update-index", "--add", "--cacheinfo", f"100644,{blob},{p}")
        tree = git(pub, "write-tree")
        env_fmt = git(clean, "log", "-1", "--format=%an%x00%ae%x00%aI", c).split("\x00")
        msg = git(clean, "log", "-1", "--format=%B", c)
        parent = git(pub, "rev-parse", "HEAD")
        env = dict(os.environ, GIT_AUTHOR_NAME=env_fmt[0], GIT_AUTHOR_EMAIL=env_fmt[1], GIT_AUTHOR_DATE=env_fmt[2])
        r = subprocess.run(["git", "-C", pub, "commit-tree", tree, "-p", parent, "-F", "-"], capture_output=True,
                           text=True, input=msg + "\n", env=env)
        if r.returncode:
            sys.exit(r.stderr)
        git(pub, "update-ref", "refs/heads/main", r.stdout.strip())
    git(pub, "reset", "-q", "--hard", "main")
    print(f"{len(todo)} commits replayed onto {head0[:7]}; main = {git(pub, 'rev-parse', '--short', 'main')}")
    final = tree_list(pub, "main")
    want = tree_list(clean, branch)
    for p, blob in keepblobs.items():
        want[p] = blob
    print("final tree matches clean clone + keep paths:", final == want)


if __name__ == "__main__":
    main()
