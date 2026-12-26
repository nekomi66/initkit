#!/usr/bin/env bash
# ==============================================================================
# InitKit · 一键发布到你的 GitHub 公开仓库
# ------------------------------------------------------------------------------
# 支持两种授权方式：
#   1) 环境变量 GITHUB_TOKEN（推荐用于非交互环境，需 repo 权限）
#        GITHUB_TOKEN=ghp_xxx ./tools/publish-to-github.sh [仓库名]
#   2) 已登录 GitHub CLI
#        gh auth login
#        ./tools/publish-to-github.sh [仓库名]
# ==============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REPO="${1:-initkit}"
TOKEN="${GITHUB_TOKEN:-}"

cd "$ROOT"

if [ -n "$TOKEN" ]; then
  command -v curl >/dev/null 2>&1 || { echo "缺少 curl" >&2; exit 1; }
  USER="$(curl -fsS -H "Authorization: Bearer $TOKEN" https://api.github.com/user \
    | python3 -c 'import sys,json;print(json.load(sys.stdin)["login"])')"
  echo "  → 当前 GitHub 用户: $USER（使用 GITHUB_TOKEN）"
  echo "  → 目标公开仓库:     https://github.com/$USER/$REPO"

  HTTP="$(curl -sS -o /tmp/initkit_repo_create.json -w '%{http_code}' -X POST \
    -H "Authorization: Bearer $TOKEN" -H "Accept: application/vnd.github+json" \
    -d "{\"name\":\"$REPO\",\"private\":false,\"auto_init\":false,\"description\":\"InitKit · DirtyInit 融合控制台\"}" \
    https://api.github.com/user/repos)"
  if [ "$HTTP" = "201" ]; then
    echo "  → 公开仓库已创建"
  elif [ "$HTTP" = "422" ]; then
    echo "  → 仓库已存在，直接推送"
  else
    echo "  ✗ 创建仓库失败（HTTP $HTTP）:" >&2
    head -c 500 /tmp/initkit_repo_create.json >&2; echo >&2
    exit 1
  fi

  git remote remove origin 2>/dev/null || true
  git remote add origin "https://github.com/$USER/$REPO.git"
  git -c http.extraHeader="AUTHORIZATION: bearer $TOKEN" push -u origin main
  echo ""
  echo "  ✓ 已发布: https://github.com/$USER/$REPO"
  echo "  ✓ Settings → Pages → Source 选 main / root 即可启用站点"
  exit 0
fi

command -v gh >/dev/null 2>&1 || { echo "缺少 gh，或请改用 GITHUB_TOKEN=... ./tools/publish-to-github.sh" >&2; exit 1; }
gh auth status >/dev/null 2>&1 || { echo "请先执行 gh auth login，或设置 GITHUB_TOKEN（需 repo 权限）" >&2; exit 1; }

USER="$(gh api user --jq .login)"
echo "  → 当前 GitHub 用户: $USER"
echo "  → 目标公开仓库:     https://github.com/$USER/$REPO"

if gh repo view "$USER/$REPO" >/dev/null 2>&1; then
  echo "  → 仓库已存在，直接推送"
  git remote remove origin 2>/dev/null || true
  git remote add origin "https://github.com/$USER/$REPO.git"
else
  echo "  → 创建公开仓库并推送"
  gh repo create "$REPO" --public --source=. --remote=origin --push
fi

git push -u origin main --force-with-lease 2>/dev/null || git push -u origin main
echo ""
echo "  ✓ 已发布: https://github.com/$USER/$REPO"
echo "  ✓ 在 Settings → Pages → Source 选 main / root 即可启用站点"
