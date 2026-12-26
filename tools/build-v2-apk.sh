#!/usr/bin/env bash
# ==============================================================================
# InitKit v2.1 · Android SDK 原生编译 + 修复 DEX 校验 + 签名脚本
# ------------------------------------------------------------------------------
# 用法：./tools/build-v2-apk.sh [输出文件名]
# 默认输出：dist/InitKit_v2.1.apk
# ==============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NAME="${1:-InitKit_v2.1.apk}"

SDK="${ANDROID_HOME:-/opt/android-sdk}"
BUILD_TOOLS="${SDK}/build-tools/35.0.0"
ANDROID_JAR="${SDK}/platforms/android-35/android.jar"

AAPT2="$BUILD_TOOLS/aapt2"
D8="$BUILD_TOOLS/d8"
ZIPALIGN="$BUILD_TOOLS/zipalign"
APKSIGNER="$BUILD_TOOLS/apksigner"
DEXDUMP="$BUILD_TOOLS/dexdump"

for bin in "$AAPT2" "$D8" "$ZIPALIGN" "$APKSIGNER" "$DEXDUMP" javac python3; do
  command -v "$bin" >/dev/null 2>&1 || { echo "缺少工具: $bin" >&2; exit 1; }
done

WORK="$ROOT/dist/_build_v2"
OUT="$ROOT/dist"
FINAL="$OUT/$NAME"
KS="$ROOT/toolchain/keystore/di_debug.keystore"

rm -rf "$WORK"
mkdir -p "$WORK/res_compiled" "$WORK/classes" "$WORK/dex" "$WORK/prebuilt_dex" "$OUT"

echo "  [1/6] 编译资源与 AndroidManifest.xml (aapt2)"
"$AAPT2" compile --dir "$ROOT/app_src/res" -o "$WORK/res.zip"
"$AAPT2" link \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/app_src/AndroidManifest.xml" \
  -A "$ROOT/app_src/assets" \
  -o "$WORK/base.apk" \
  "$WORK/res.zip"

echo "  [2/6] 编译 InitKit Java 源码 (javac)"
find "$ROOT/app_src/stubs" "$ROOT/app_src/java" -name "*.java" > "$WORK/sources.txt"
javac -source 11 -target 11 -encoding UTF-8 \
  -cp "$ANDROID_JAR" \
  -d "$WORK/classes" \
  @"$WORK/sources.txt"

# 移除仅编译期使用的 stub，避免与 classes2.dex 冲突
rm -rf "$WORK/classes/com/dirty/init/service"

echo "  [3/6] 生成 classes3.dex (d8 --min-api 28)"
CLASS_FILES=()
while IFS= read -r -d '' f; do
  CLASS_FILES+=("$f")
done < <(find "$WORK/classes" -name "*.class" -print0)

"$D8" --min-api 28 --lib "$ANDROID_JAR" --output "$WORK/dex" "${CLASS_FILES[@]}"
mv "$WORK/dex/classes.dex" "$WORK/dex/classes3.dex"

echo "  [4/6] 准备并校验核心 classes.dex / classes2.dex"
python3 - "$ROOT" "$WORK/prebuilt_dex" <<'PY'
import hashlib, os, struct, sys, zipfile, zlib

root, out_dir = sys.argv[1], sys.argv[2]
prebuilt_src = os.path.join(root, "app_src", "prebuilt_dex")
apk_src = os.path.join(root, "downloads", "dirtyinit_v2.0.apk")

for name in ("classes.dex", "classes2.dex"):
    p_path = os.path.join(prebuilt_src, name)
    if os.path.exists(p_path):
        data = bytearray(open(p_path, "rb").read())
    else:
        with zipfile.ZipFile(apk_src) as z:
            data = bytearray(z.read(name))
    # 重新计算标准 SHA-1 与 Adler32 校验和（修复原 v2.0 闪退根因）
    sha1 = hashlib.sha1(data[32:]).digest()
    data[12:32] = sha1
    cksum = zlib.adler32(data[12:]) & 0xffffffff
    struct.pack_into("<I", data, 8, cksum)
    open(os.path.join(out_dir, name), "wb").write(data)
PY

# 保存一份干净的 prebuilt_dex 以便后续重复构建
mkdir -p "$ROOT/app_src/prebuilt_dex"
cp "$WORK/prebuilt_dex/classes.dex" "$ROOT/app_src/prebuilt_dex/classes.dex"
cp "$WORK/prebuilt_dex/classes2.dex" "$ROOT/app_src/prebuilt_dex/classes2.dex"

echo "  [5/6] 打包 DEX 与原生库并对齐签名 (zipalign + apksigner)"
python3 - "$WORK/base.apk" "$WORK/merged.apk" "$WORK/prebuilt_dex/classes.dex" "$WORK/prebuilt_dex/classes2.dex" "$WORK/dex/classes3.dex" "$ROOT/app_src/lib/arm64-v8a/libdfi_exploit.so" <<'PY'
import sys, zipfile

base_apk, out_apk, dex1, dex2, dex3, so_path = sys.argv[1:7]

with zipfile.ZipFile(base_apk, "r") as zin, zipfile.ZipFile(out_apk, "w") as zout:
    for item in zin.infolist():
        if item.filename.startswith("META-INF/"):
            continue
        data = zin.read(item.filename)
        # 保留 resources.arsc 等原有压缩方式（必须 STORED）
        zi = zipfile.ZipInfo(item.filename)
        zi.compress_type = item.compress_type
        zout.writestr(zi, data)

    for arc, path in [
        ("classes.dex", dex1),
        ("classes2.dex", dex2),
        ("classes3.dex", dex3),
    ]:
        zi = zipfile.ZipInfo(arc)
        zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, open(path, "rb").read())

    # .so 原生库使用 STORED 配合 zipalign -p 页对齐
    zi_so = zipfile.ZipInfo("lib/arm64-v8a/libdfi_exploit.so")
    zi_so.compress_type = zipfile.ZIP_STORED
    zout.writestr(zi_so, open(so_path, "rb").read())
PY

"$ZIPALIGN" -p -f 4 "$WORK/merged.apk" "$WORK/aligned.apk"

"$APKSIGNER" sign \
  --ks "$KS" \
  --ks-key-alias "${DI_KEY_ALIAS:-androiddebugkey}" \
  --ks-pass "pass:${DI_KS_PASS:-android}" \
  --key-pass "pass:${DI_KEY_PASS:-android}" \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --out "$FINAL" \
  "$WORK/aligned.apk"

echo "  [6/6] 严格校验 APK 签名、Manifest 与全部 DEX 校验和"
"$APKSIGNER" verify --verbose "$FINAL" | sed -n '1,6p'
"$AAPT2" dump badging "$FINAL" | grep -E "package:|application-label:|launchable-activity:"

# 逐个验证最终 APK 内所有 DEX 文件（确保 dexdump 0 错误）
mkdir -p "$WORK/verify_dex"
unzip -o "$FINAL" "classes*.dex" -d "$WORK/verify_dex" >/dev/null
for d in "$WORK/verify_dex"/classes*.dex; do
  "$DEXDUMP" -f "$d" >/dev/null
  echo "  ✓ DEX 校验通过: $(basename "$d")"
done

echo ""
echo "  ✓ 构建完成: $FINAL"
echo "  ✓ 大小: $(du -h "$FINAL" | cut -f1)"
echo "  ✓ SHA-256: $(sha256sum "$FINAL" | cut -d' ' -f1)"
