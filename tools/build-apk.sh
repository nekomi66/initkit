#!/usr/bin/env bash
# ==============================================================================
# InitKit · 从 toolchain/apk_src 重新构建 APK
# ------------------------------------------------------------------------------
# 依赖：apktool、zipalign、apksigner、zip、Java
#   用法：./tools/build-apk.sh [输出文件名]
#   默认：dirtyinit_initkit_v1.0.apk，产物写入 dist/
# 签名：toolchain/keystore/di_debug.keystore（仅调试用）
# ==============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NAME="${1:-dirtyinit_initkit_v1.0.apk}"
OUT="$ROOT/dist"
RAW="$OUT/initkit-raw.apk"
ALIGNED="$OUT/initkit-aligned.apk"
FINAL="$OUT/$NAME"
KS="$ROOT/toolchain/keystore/di_debug.keystore"
KS_PASS="${DI_KS_PASS:-android}"
KEY_PASS="${DI_KEY_PASS:-android}"
KEY_ALIAS="${DI_KEY_ALIAS:-androiddebugkey}"

for t in apktool zipalign apksigner python3; do
  command -v "$t" >/dev/null 2>&1 || { echo "缺少工具: $t" >&2; exit 1; }
done

mkdir -p "$OUT"

echo "  → 回编译 toolchain/apk_src"
apktool b "$ROOT/toolchain/apk_src" -o "$RAW"

# 清除反编译时带出的旧签名，避免与新签名混淆
python3 - "$RAW" <<'PY'
import os, sys, zipfile
p = sys.argv[1]
tmp = p + ".tmp"
with zipfile.ZipFile(p) as zin, zipfile.ZipFile(tmp, "w") as zout:
    for item in zin.infolist():
        if item.filename.startswith("META-INF/"):
            continue
        zout.writestr(item, zin.read(item))
os.replace(tmp, p)
PY

echo "  → zipalign"
zipalign -f 4 "$RAW" "$ALIGNED"

echo "  → apksigner 签名"
apksigner sign \
  --ks "$KS" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --out "$FINAL" "$ALIGNED"

echo "  → 校验签名"
apksigner verify --verbose "$FINAL" | sed -n '1,8p'

echo ""
echo "  ✓ 构建完成: $FINAL"
echo "  ✓ 大小: $(du -h "$FINAL" | cut -f1)"
echo "  ✓ SHA-256: $(sha256sum "$FINAL" | cut -d' ' -f1)"
