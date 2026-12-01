"""Pre-push: make a clean copy of a mod repo whose history holds no restricted-derived art.

Every image blob ever committed is classified like the audit does (CHECK = pixel copy of restricted or unknown-licence
art, DERIVED = same silhouette and shading). The repo is cloned to <out>, those blobs are removed from every commit of
the clone (git filter-branch --index-filter), the clone is rescanned, and you push from the clone. The working repo and
its history are never touched.

The clone also loses every private path listed in assetAudit.privatePaths (workspace.config.json): a list of regular
expressions matched against repo paths, for files that stay on your machine, for example "(^|/)notes/" or
"(^|/)CLAUDE\\.local\\.md$". The default is empty: nothing is stripped but flagged art, and the kit's own .claude/ folder
is never touched unless you list it. Tags are rewritten with their commits.

Usage (from the kit folder):
  python -I tools/asset-audit/clean_history.py <repo-dir> --scan            # list flagged blobs in history
  python -I tools/asset-audit/clean_history.py <repo-dir> <out-dir>        # clean clone at <out-dir>, then rescan
Then, in <out-dir>: add the remote and push when you have decided to publish.
"""
import importlib.util
import os
import re
import subprocess
import sys

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("audit", os.path.join(HERE, "audit.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)

IMG = (".png",)
CFG = audit.config()
# One extended regular expression (grep -E and Python re), or None when nothing is private.
PRIVATE = "|".join(f"({p})" for p in CFG["privatePaths"]) or None
if PRIVATE and "'" in PRIVATE:
    sys.exit("assetAudit.privatePaths: patterns may not contain a single quote")


def private_paths(repo):
    """Every path in the repo's history that matches PRIVATE."""
    if not PRIVATE:
        return []
    rx = re.compile(PRIVATE)
    names = git(repo, "log", "--all", "--name-only", "--format=").splitlines()
    return sorted({p for p in names if p and rx.search(p)})


def git(repo, *args, data=False):
    out = subprocess.run(["git", "-C", repo, *args], capture_output=True, check=True)
    return out.stdout if data else out.stdout.decode("utf-8", "replace")


def classify(data, idx):
    """'CHECK', 'DERIVED' or None, as audit.audit() decides for one file."""
    hits = idx.get(audit.sha(data), set())
    if hits and any(audit.licence(s) is None for s, _ in hits):
        return "CHECK"
    sk = audit.shape(data)
    for s, q in (idx.get(sk, set()) if sk else ()):
        if audit.licence(s) is None:
            same, corr = audit.likeness(data, audit.DATA[(s, q)])
            if corr >= 0.8 or same >= 0.3:
                return "DERIVED"
    return None


def flagged_blobs(repo, idx):
    seen, bad = set(), {}
    for line in git(repo, "rev-list", "--objects", "--all").splitlines():
        parts = line.split(" ", 1)
        if len(parts) != 2 or not parts[1].lower().endswith(IMG) or parts[0] in seen:
            continue
        seen.add(parts[0])
        if git(repo, "cat-file", "-t", parts[0]).strip() != "blob":
            continue
        kind = classify(git(repo, "cat-file", "blob", parts[0], data=True), idx)
        if kind:
            bad[parts[0]] = (kind, parts[1])
    return bad


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        sys.exit(2)
    repo = os.path.abspath(sys.argv[1])
    print("indexing sources (can take minutes)...", flush=True)
    idx = audit.index(CFG)
    bad = flagged_blobs(repo, idx)
    for blob, (kind, path) in sorted(bad.items(), key=lambda kv: kv[1][1]):
        print(f"  {kind:7s} {blob[:10]} {path}")
    print(f"{len(bad)} flagged blob(s) in the history of {repo}")
    private = private_paths(repo)
    print(f"{len(private)} private path(s) in the history: {' '.join(private)}")
    if sys.argv[2] == "--scan" or not (bad or private):
        return
    out = os.path.abspath(sys.argv[2])
    if os.path.exists(out):
        sys.exit(f"{out} exists: choose a new folder")
    subprocess.run(["git", "clone", "--no-local", "--quiet", repo, out], check=True)
    # Make every branch local in the clone, so all of them get rewritten.
    for ref in git(out, "for-each-ref", "--format=%(refname:short)", "refs/remotes/origin").split():
        if "/" not in ref:
            continue  # "origin" = origin/HEAD
        name = ref.split("/", 1)[1]
        if name != "HEAD" and not git(out, "branch", "--list", name).strip():
            git(out, "branch", name, ref)
    git(out, "remote", "remove", "origin")
    listfile = os.path.join(out, ".git", "flagged-blobs.txt")
    with open(listfile, "w") as f:
        f.write("\n".join(bad) + "\n")
    # For each commit: drop index entries whose blob id is flagged, then the private paths.
    script = ("git ls-files -s | awk 'NR==FNR{bad[$1];next} ($2 in bad){sub(/^[^\\t]*\\t/,\"\"); print}' "
              f"'{listfile.replace(os.sep, '/')}' - | while IFS= read -r p; do git rm -q --cached -- \"$p\"; done")
    if PRIVATE:
        script += f"; git ls-files | grep -E '{PRIVATE}' | while IFS= read -r p; do git rm -q --cached -- \"$p\"; done"
    env = dict(os.environ, FILTER_BRANCH_SQUELCH_WARNING="1")
    subprocess.run(["git", "-C", out, "filter-branch", "--force", "--prune-empty", "--index-filter", script,
                    "--tag-name-filter", "cat", "--", "--all"], check=True, env=env)
    for ref in git(out, "for-each-ref", "--format=%(refname)", "refs/original").split():
        git(out, "update-ref", "-d", ref)
    git(out, "reflog", "expire", "--expire=now", "--all")
    git(out, "gc", "--prune=now", "--quiet")
    left = flagged_blobs(out, idx)
    left_private = private_paths(out)
    print(f"clean clone: {out}; flagged blobs left: {len(left)}; private paths left: {len(left_private)}")
    if left or left_private:
        sys.exit(1)


if __name__ == "__main__":
    main()
