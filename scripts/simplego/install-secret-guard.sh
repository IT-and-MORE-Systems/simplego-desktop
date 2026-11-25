#!/bin/sh
# Installs the SimpleGo secret guard as this clone's pre-commit hook. One command, from anywhere
# inside the clone (Git Bash on Windows, any shell on Linux):
#
#   sh scripts/simplego/install-secret-guard.sh
#
# It writes the hook into the clone's hooks folder (not committed) and, once, the clone's list of
# local names, .git/info/simplego-guard-local, seeded with this machine's user and host name.
# The git configuration is not changed. scripts/simplego/README.md describes the guard.
set -eu

root=$(git rev-parse --show-toplevel)
hooks=$(git rev-parse --git-path hooks)
mkdir -p "$hooks"
hook="$hooks/pre-commit"
if [ -e "$hook" ] && ! grep -q "simplego secret guard" "$hook"; then
  echo "A different pre-commit hook exists: $hook. Not replaced; merge it by hand." >&2
  exit 1
fi
cat > "$hook" <<'HOOK'
#!/bin/sh
# simplego secret guard, installed by scripts/simplego/install-secret-guard.sh
root=$(git rev-parse --show-toplevel)
for py in python3 python; do
  if command -v "$py" >/dev/null 2>&1 && "$py" -c 'import sys; sys.exit(0 if sys.version_info >= (3, 8) else 1)' >/dev/null 2>&1; then
    exec "$py" "$root/scripts/simplego/secret-guard.py"
  fi
done
echo "SimpleGo secret guard: no Python 3.8 or newer found, the commit is refused." >&2
exit 1
HOOK
chmod +x "$hook"

local_list=$(git rev-parse --git-path info/simplego-guard-local)
mkdir -p "$(dirname "$local_list")"
if [ ! -e "$local_list" ]; then
  {
    echo "# SimpleGo secret guard: names of our machines, users and servers, one per line, matched"
    echo "# without case. This file lives in .git/info and is never committed. Add server host names,"
    echo "# real names and anything else that must not reach the repository."
    for n in "$(id -un 2>/dev/null || true)" "${USERNAME:-}" "$(hostname 2>/dev/null || true)" "${COMPUTERNAME:-}"; do
      case "$n" in
        ""|root|user|tester|builder|runner) ;;
        *) echo "$n" ;;
      esac
    done | sort -fu
  } > "$local_list"
fi

echo "Installed: $hook"
echo "Local names: $local_list ($(grep -vc '^#' "$local_list" || true) entries)"
