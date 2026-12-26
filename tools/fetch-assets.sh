#!/usr/bin/env bash
# ==============================================================================
# InitKit · 拉取上游发行产物与图片资源并校验 SHA-256
# ------------------------------------------------------------------------------
# 本仓库默认只保存文本源码；APK / 调优脚本 / 截图等二进制文件由本脚本从上游
# 按固定 commit/分支拉取，并用 docs/CHECKSUMS.sha256 逐项校验。
# GitHub Actions 在发布 Pages / Release 前会自动执行本脚本。
# ==============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BASE="${INITKIT_ASSET_BASE:-https://raw.githubusercontent.com/chenwentao123456/dirtyinit/main}"

FILES=(
  "downloads/dirtyinit_adb5555_combined.apk"
  "downloads/dirtyinit_adb5555_combined_README.txt"
  "downloads/dirtyinit.apk"
  "downloads/dirtyinit-hw.sh"
  "downloads/dirtyinit_tools3.apk"
  "downloads/dirtyinit_v2.0.apk"
  "downloads/dirtyinit_v2_usage.txt"
  "downloads/使用说明.txt"
)
IMAGES=("assets/author-96.jpg" "assets/author.jpg" "assets/ui-dashboard.webp" "assets/ui-settings.webp")

mkdir -p "$ROOT/downloads" "$ROOT/assets"

for f in "${FILES[@]}"; do
  if [ ! -f "$ROOT/$f" ]; then
    printf '  ↓ %s\n' "$f"
    curl -fsSL --retry 3 "$BASE/$f" -o "$ROOT/$f"
  else
    printf '  ✓ 保留本地文件 %s\n' "$f"
  fi
done

for f in "${IMAGES[@]}"; do
  if [ ! -f "$ROOT/$f" ]; then
    printf '  ↓ %s\n' "$f"
    curl -fsSL --retry 3 "$BASE/$f" -o "$ROOT/$f" || printf '  ! 跳过可选图片 %s\n' "$f"
  fi
done

printf '\n  校验 SHA-256...\n'
( cd "$ROOT" && sha256sum -c docs/CHECKSUMS.sha256 )
printf '  ✓ 全部通过\n'
