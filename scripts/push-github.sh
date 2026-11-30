#!/usr/bin/env bash
# Push this project to GitHub as a NEW repo. Requires: git + GitHub auth (gh CLI recommended).
# Usage: ./scripts/push-github.sh <github-user-or-org> <repo-name> [private|public]
set -euo pipefail

OWNER="${1:-}"; REPO="${2:-HackerZ24}"; VIS="${3:-private}"
[ -z "$OWNER" ] && { echo "Usage: $0 <github-user-or-org> <repo-name> [private|public]"; exit 1; }

cd "$(dirname "$0")/.."

# 1) clean uploads (already ignored by .gitignore, but enforce)
rm -rf app/build build .gradle || true
rm -f local.properties || true

if ! command -v gh >/dev/null 2>&1; then
  echo "⚠ 'gh' CLI not found. Install GitHub CLI (sudo apt install gh) then 'gh auth login'."
  echo "  Fallback below uses plain git; you'll need a token/SSH key."
fi

git init -b main 2>/dev/null || git init
git add -A
git commit -m "HACKER Z24 v3: clean rebuild + built-in VPN/MITM capture (personal use + permission)" 2>/dev/null || echo "(nothing new to commit)"

if command -v gh >/dev/null 2>&1; then
  gh repo create "$OWNER/$REPO" --"$VIS" --source=. --remote=origin --push
else
  echo "Create an empty repo '$OWNER/$REPO' on github.com, then:"
  echo "  git remote add origin git@github.com:$OWNER/$REPO.git"
  echo "  git push -u origin main"
  echo "(use https://github.com/$OWNER/$REPO.git + a Personal Access Token if not using SSH)"
fi
echo "✔ Done. Then on Kali: git clone https://github.com/$OWNER/$REPO.git"
