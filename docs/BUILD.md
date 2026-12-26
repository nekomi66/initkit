# 重新构建 payload 与 APK

本仓库保留了 `dirtyinit-tool` 的完整工程树，可按需二次开发。以下步骤在 Linux 上验证思路，Windows 路径请按实际调整。

## 依赖

- Java（apktool / apksigner 需要）
- `apktool` 2.12+
- Android SDK Build-Tools（`apksigner`、`zipalign`）
- Python 3 + `keystone-engine`（`pip install keystone-engine`）

## 流程

```bash
# 0. 一键构建当前工程（可选，产物在 dist/）
./tools/build-apk.sh                # -> dist/dirtyinit_initkit_v1.0.apk

# 1. 反编译基准 APK（如从零开始）
apktool d downloads/dirtyinit.apk -o toolchain/apk_src

# 2. 生成 ARM64 payload（按目标功能选择）
python3 toolchain/generators/gen_payload.py            # -> payload_576_adb.bin
python3 toolchain/generators/gen_payload_props.py      # -> adb / thoff / thon
python3 toolchain/generators/gen_payload_cpu.py        # -> cpu
python3 toolchain/generators/gen_payload_relay_direct.py

# 3. 应用 Material 3 UI 补丁与 payload 选择逻辑
python3 toolchain/generators/apply_md3.py
python3 toolchain/generators/patch_payload_select.py
python3 toolchain/generators/patch_payload_select2.py

# 4. 回编译与签名
apktool b toolchain/apk_src -o out_unsigned.apk
zipalign -v 4 out_unsigned.apk out_aligned.apk
apksigner sign --ks toolchain/keystore/di_debug.keystore --out initkit_custom.apk out_aligned.apk
```

## 注意事项

- `toolchain/keystore/di_debug.keystore` 仅供本地复现，勿用于正式分发。
- debug 签名与官方原版冲突，安装前先卸载 `com.dirty.init`。
- 修改 grep 自定义 UI 时只改 `smali_patches/` 与 `toolchain/apk_src/`，不要改动 `downloads/` 中的上游原始 APK，便于随时用 `./tools/initkit.sh verify` 校验完整性。
- payload 严格遵守 0x240 布局约定，详见 `docs/PRIVILEGE-ESCALATION.md`。
- `dirtyinit_initkit_v1.0.apk` 即由上述 `apktool b` 流程产出：脚本会清除旧签名、`zipalign` 对齐并启用 v3 签名。
