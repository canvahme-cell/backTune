#!/usr/bin/env bash
# SessionStart hook (laptop and Claude Code on the web).
# Keeps this checkout in step with GitHub so the two places never drift apart:
#   - fetches origin
#   - on main: fast-forwards to origin/main (never merges, never touches
#     uncommitted work; if that is not possible it only warns)
#   - prints [sync] lines that Claude sees at the start of the session
# It always exits 0: a sync problem must never block the session.

cd "${CLAUDE_PROJECT_DIR:-.}" 2>/dev/null || exit 0
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || exit 0

export GIT_TERMINAL_PROMPT=0
fetch() { if command -v timeout >/dev/null 2>&1; then timeout 30 git fetch --quiet --prune origin; else git fetch --quiet --prune origin; fi; }
if ! fetch 2>/dev/null; then
  echo "[sync] Could not reach GitHub, working offline. Pull before pushing."
  exit 0
fi
git rev-parse --verify --quiet origin/main >/dev/null || { echo "[sync] origin/main does not exist yet."; exit 0; }

branch=$(git rev-parse --abbrev-ref HEAD 2>/dev/null)

if [ "$branch" = "main" ]; then
  behind=$(git rev-list --count HEAD..origin/main)
  if [ "$behind" -gt 0 ]; then
    if git merge --ff-only --quiet origin/main >/dev/null 2>&1; then
      echo "[sync] Pulled $behind new commit(s) from GitHub into main."
    else
      echo "[sync] WARNING: main could not fast-forward to origin/main (the histories diverged, or uncommitted changes are in the way). Tell the user before editing anything."
    fi
  fi
fi

ahead=$(git rev-list --count origin/main..HEAD)
behind=$(git rev-list --count HEAD..origin/main)
dirty=$(git status --porcelain | wc -l | tr -d ' ')
echo "[sync] Branch $branch: $ahead ahead / $behind behind origin/main, $dirty uncommitted file(s)."

# Work pushed from somewhere else (for example a Claude on the web branch) that main lacks.
others=$(git branch -r --no-merged origin/main 2>/dev/null | sed 's/^ *//' | grep -v -e '^origin/HEAD' -e "^origin/$branch\$")
if [ -n "$others" ]; then
  echo "[sync] Branches on GitHub not merged into main yet:"
  echo "$others" | sed 's/^/[sync]   /'
fi
exit 0
