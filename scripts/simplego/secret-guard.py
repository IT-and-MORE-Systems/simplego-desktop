#!/usr/bin/env python3
"""
SimpleGo secret guard: refuses a commit that adds secrets or data of our machines.

Runs as the repository's pre-commit hook (installed by scripts/simplego/install-secret-guard.sh)
and checks what the commit adds: the staged file names and the added lines. It can also check
every tracked file (--all). Findings are printed masked (at most the first 4 and the last 4
characters), never in full.

  python3 scripts/simplego/secret-guard.py           staged changes (the hook)
  python3 scripts/simplego/secret-guard.py --all     every tracked file of the working tree
  python3 scripts/simplego/secret-guard.py --all --since v7.1.4
                                                     the tracked files that differ from upstream's tag

Allowed values and paths: scripts/simplego/secret-guard-allow.txt (committed).
Names and folders of our own machines, users and servers: .git/info/simplego-guard-local (never committed;
one literal per line, matched without case in the added lines and the file names; a line written as *word*
also matches inside other words). See scripts/simplego/README.md.
"""
import fnmatch
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, check=True).stdout


ROOT = git("rev-parse", "--show-toplevel").decode().strip()
GIT_DIR = git("rev-parse", "--git-dir").decode().strip()
ALLOW_FILE = os.path.join(HERE, "secret-guard-allow.txt")
LOCAL_FILE = os.path.join(GIT_DIR if os.path.isabs(GIT_DIR) else os.path.join(ROOT, GIT_DIR), "info", "simplego-guard-local")


def mask(v):
    n = len(v)
    if n >= 12:
        return v[:4] + "..." + v[-4:]
    if n >= 8:
        return v[:2] + "..." + v[-2:]
    if n >= 4:
        return v[:1] + "..." + v[-1:]
    return "*" * n


# ---- content rules: (kind, regex, group) ----
OCTET = r"(?:25[0-5]|2[0-4]\d|1?\d?\d)"
CONTENT = [
    ("private-key", re.compile(r"-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY(?: BLOCK)?-----"), 0),
    ("private-key", re.compile(r"PuTTY-User-Key-File-\d"), 0),
    ("token", re.compile(r"\bgh[pousr]_[A-Za-z0-9]{30,}"), 0),
    ("token", re.compile(r"\bgithub_pat_[A-Za-z0-9_]{20,}"), 0),
    ("token", re.compile(r"\bsk-ant-[A-Za-z0-9_\-]{20,}"), 0),
    ("token", re.compile(r"\bsk-[A-Za-z0-9]{32,}\b"), 0),
    ("token", re.compile(r"\bAKIA[0-9A-Z]{16}\b"), 0),
    ("token", re.compile(r"\bxox[baprs]-[A-Za-z0-9-]{10,}"), 0),
    ("token", re.compile(r"\bAIza[0-9A-Za-z_\-]{35}\b"), 0),
    ("token", re.compile(r"\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}"), 0),
    ("token", re.compile(r"""(?i)\b(?:[a-z_]*token|api[_-]?key|secret(?:[_-]?key)?|client[_-]?secret|auth[_-]?key)\b["']?\s*[:=]\s*["']([A-Za-z0-9_\-+/=.]{16,})["']"""), 1),
    ("activation-code", re.compile(r"(?<![\w+])\d{6} ?\+ ?\d{6}(?![\w+])"), 0),
    ("password", re.compile(r"""(?i)\b(?:pass(?:word|phrase|wd)?|pwd)\b["']?\s*(?:[:=]|to|is)\s*["']([^"'\s]{4,})["']"""), 1),
    ("password", re.compile(r"""\b[A-Z_]*(?:PASSWORD|PASSPHRASE|PASSWD)[A-Z_]*=([^\s"'$]{4,})"""), 1),
    ("onion-address", re.compile(r"(?i)\b[a-z2-7]{56}\.onion\b"), 0),
    ("ip-address", re.compile(r"(?<![\w.])(?:" + OCTET + r"\.){3}" + OCTET + r"(?![\w.]|\.\d)"), 0),
    # the domain in lower case: Kotlin's labels (this@Class.member) are not addresses
    ("mail-address", re.compile(r"\b[A-Za-z0-9._%+-]+@(?:[a-z0-9-]+\.)+[a-z]{2,}\b"), 0),
    ("phone-number", re.compile(r"(?<![\w+])\+\d{1,3}[ \-/]?\(?\d{2,5}\)?[ \-/]?\d{3,}(?:[ \-/]?\d{1,6})?(?!\w)"), 0),
    ("user-path", re.compile(r"(?i)\b[A-Z]:[\\/]+Users[\\/]+([^\\/\s\"'`<>]+)"), 1),
    ("user-path", re.compile(r"(?<![\w.])/home/([a-z_][a-z0-9_-]{1,31})(?=/|\b)"), 1),
    ("secrets-path", re.compile(r"(?i)(?<![\w-])_secrets\b"), 0),
    ("test-only-key-id", re.compile(r"(?i)\bdbbf11596d8029cbde96c679267d911e\b"), 0),
]

# ---- file name rules ----
NAMES = [
    ("local-file", re.compile(r"(?i)(^|/)(CLAUDE\.local\.md|local\.properties|\.env(\.[^/]*)?|\.build-commit)$")),
    ("secrets-path", re.compile(r"(?i)(^|/)_secrets(/|$)")),
    ("key-file", re.compile(r"(?i)(^|/)(id_(rsa|dsa|ecdsa|ed25519)|[^/]*\.(p12|pfx|jks|keystore|ppk)|[^/]*(signing-key|private[-_]?key)[^/]*)$")),
    ("activation-file", re.compile(r"(?i)\.sxact$")),
]


def ip_allowed(v):
    a = [int(x) for x in v.split(".")]
    if a[0] == 127 or v == "0.0.0.0" or a[0] == 255 or a == [255, 255, 255, 255]:
        return True
    # documentation ranges (RFC 5737)
    return a[:3] in ([192, 0, 2], [198, 51, 100], [203, 0, 113])


def load_allow():
    paths, values = [], []
    if not os.path.isfile(ALLOW_FILE):
        return paths, values
    for line in open(ALLOW_FILE, encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        what, kind, rest = line.split(None, 2)
        if what == "path":
            paths.append((kind, rest))
        elif what == "value":
            values.append((kind, re.compile(rest)))
    return paths, values


def load_local():
    if not os.path.isfile(LOCAL_FILE):
        return []
    out = []
    for line in open(LOCAL_FILE, encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        if len(line) > 2 and line.startswith("*") and line.endswith("*"):
            # *word*: also inside other words and identifiers
            out.append(re.compile(r"(?i)" + re.escape(line[1:-1])))
        else:
            out.append(re.compile(r"(?i)(?<![A-Za-z0-9])" + re.escape(line) + r"(?![A-Za-z0-9])"))
    return out


ALLOW_PATHS, ALLOW_VALUES = load_allow()
LOCAL = load_local()


def path_allowed(kind, path):
    return any((k == "*" or k == kind) and fnmatch.fnmatchcase(path, g) for k, g in ALLOW_PATHS)


def value_allowed(kind, v):
    if kind == "ip-address" and ip_allowed(v):
        return True
    # a phone number has at least 8 digits; "+123456" in a test is not one
    if kind == "phone-number" and sum(ch.isdigit() for ch in v) < 8:
        return True
    return any((k == "*" or k == kind) and rx.fullmatch(v) for k, rx in ALLOW_VALUES)


def check_line(path, lineno, line, out):
    for kind, rx, g in CONTENT:
        for m in rx.finditer(line):
            v = m.group(g) if g else m.group(0)
            if v and not value_allowed(kind, v) and not path_allowed(kind, path):
                out.append((path, lineno, kind, mask(v)))
    for rx in LOCAL:
        for m in rx.finditer(line):
            if not path_allowed("local-name", path):
                out.append((path, lineno, "local-name", mask(m.group(0))))


def check_name(path, out):
    for kind, rx in NAMES:
        if rx.search(path) and not path_allowed(kind, path):
            out.append((path, 0, kind, "(file name)"))
    for rx in LOCAL:
        if rx.search(path) and not path_allowed("local-name", path):
            out.append((path, 0, "local-name", "(file name)"))


def check_blob(path, data, out):
    if data.startswith(b"SXACT") and not path_allowed("activation-file", path):
        out.append((path, 0, "activation-file", "(SXACT content)"))
    if b"\0" in data[:8000]:
        text = data.decode("latin-1")
        for kind, rx, g in CONTENT[:2]:
            if rx.search(text) and not path_allowed(kind, path):
                out.append((path, 0, kind, "(binary)"))
        return True
    return False


def staged():
    out = []
    names = git("diff", "--cached", "--name-only", "-z", "--diff-filter=ACMR").decode("utf-8", "surrogateescape").split("\0")
    names = [n for n in names if n]
    binary = set()
    for n in names:
        check_name(n, out)
        data = git("show", ":" + n)
        if check_blob(n, data, out):
            binary.add(n)
    diff = git("diff", "--cached", "-U0", "--no-color", "--no-ext-diff", "--diff-filter=ACMR", "--src-prefix=a/", "--dst-prefix=b/").decode("utf-8", "surrogateescape")
    path, lineno = None, 0
    for line in diff.split("\n"):
        if line.startswith("+++ "):
            p = line[4:]
            if p.startswith('"') and p.endswith('"'):
                p = p[1:-1]
            path = p[2:] if p.startswith("b/") else None
        elif line.startswith("@@"):
            m = re.search(r"\+(\d+)", line)
            lineno = int(m.group(1)) if m else 0
        elif line.startswith("+") and path and path not in binary:
            check_line(path, lineno, line[1:], out)
            lineno += 1
    return out


def everything(since=None):
    out = []
    names = [n for n in git("ls-files", "-z").decode("utf-8", "surrogateescape").split("\0") if n]
    if since:
        changed = set(git("diff", "--name-only", "-z", since, "--").decode("utf-8", "surrogateescape").split("\0"))
        names = [n for n in names if n in changed]
    for n in names:
        check_name(n, out)
        full = os.path.join(ROOT, n)
        if not os.path.isfile(full):
            continue
        data = open(full, "rb").read()
        if check_blob(n, data, out):
            continue
        for i, line in enumerate(data.decode("utf-8", "surrogateescape").split("\n"), 1):
            check_line(n, i, line, out)
    return out


def main():
    os.chdir(ROOT)
    args = sys.argv[1:]
    since = args[args.index("--since") + 1] if "--since" in args else None
    found = everything(since) if "--all" in args else staged()
    if not found:
        return 0
    print("SimpleGo secret guard: %d finding(s), the commit is refused." % len(found), file=sys.stderr)
    for path, lineno, kind, masked in found:
        where = "%s:%d" % (path, lineno) if lineno else path
        print("  %s  %s  %s" % (where, kind, masked), file=sys.stderr)
    print("Move the value out of the repository (scripts/simplego/README.md). A value that is meant to be\n"
          "public goes into scripts/simplego/secret-guard-allow.txt with the reason.", file=sys.stderr)
    return 1


sys.exit(main())
