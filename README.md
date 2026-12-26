# InitKit · DirtyInit 融合控制台

把三个上游仓库融合成一个属于你自己的工具：

| 上游 | 原角色 | 在 InitKit 中的去向 |
|---|---|---|
| `chenwentao123456.github.io/dirtyinit` | 产品官网 / 下载站 | 重写为 Apple 设计语言的交互式控制台 `index.html` / `styles.css` / `app.js` |
| `chenwentao123456/dirtyinit` | 站点源码 + 4 个 APK / 调优脚本发行物 | 完整收入 `downloads/` 并附全量 SHA-256 清单 |
| `chenwentao123456/dirtyinit-tool` | apktool 工程、ARM64 payload 生成器、M3 UI 补丁、分析文档 | 完整收入 `toolchain/` |

**原创新增**：一键 ADB 5555 脚本、统一 CLI、命令实时生成器、iOS 控制中心风格界面、提权链路可视化、硬件调优编排器、本地 API 桥客户端、GitHub Actions 自动发布。

> 仅用于**自有已授权设备**的安全研究、测试与系统调优。请勿用于任何未授权设备。

---

## 发布到你的 GitHub 公开仓库

```bash
# 首次：安装 gh 并登录（https://cli.github.com）
gh auth login

# 一键创建公开仓库 initkit 并推送（也可传入自定义仓库名）
./tools/publish-to-github.sh
```

推送后在仓库 Settings → Pages 选择 `main` / root 即可启用在线控制台；打 `v*` tag 时 GitHub Actions 会自动创建带 APK 的 Release。

本仓库已通过 GitHub Actions 部署 Pages，并构建了 `dirtyinit_initkit_v1.0.apk` 放入 `downloads/`；可用 `./tools/build-apk.sh` 一键复现。

## 快速开始

### 1. 打开控制台

仓库根目录即静态站点，启用 GitHub Pages（Settings → Pages → Deploy from a branch → `main` / root）即可访问；本地可直接打开 `index.html` 或运行 `python3 -m http.server 8080`。

### 2. 一键开启 ADB 5555

```bash
# 若仓库中尚无二进制发行物，先从上游拉取并校验 SHA-256
./tools/fetch-assets.sh

# 预览完整流程（不改动设备）
./tools/onekey-adb.sh --dry-run

# 首次使用：安装 APK 并自动开启 ADB 5555
./tools/onekey-adb.sh --apk downloads/dirtyinit_adb5555_combined.apk

# 指定手机 IP 与 USB 序列号
./tools/onekey-adb.sh --ip 192.168.1.23 --serial R58M1234567
```

脚本会自动完成：检查 adb 设备 → 触发 DirtyInit payload → 轮询 `service.adb.tcp.port=5555` → 探测 `wlan0` IP → `adb connect` → 验证 `/data/local/tmp/dirtyinit id`。

也可以直接在网页控制台填写 IP / 端口 / 发行版，实时生成命令并下载一份专属的 `initkit-onekey-adb.sh`。

> 普通 `adb shell` 不具备页缓存写入能力，无法独立完成提权；一键脚本负责串联由 DirtyInit App 内 ARM64 payload 完成的 init 域属性写入。执行前请解锁并点亮屏幕。

### 3. 统一 CLI

```bash
./tools/initkit.sh adb 192.168.1.23 5555   # 一键开启 ADB
./tools/initkit.sh deploy v2               # 触发 v2.00 payload
./tools/initkit.sh shell id                # init relay 执行命令
./tools/initkit.sh status                  # 设备 / 5555 / relay / SELinux 状态
./tools/initkit.sh tune beast              # 推送并运行调优脚本
./tools/initkit.sh restore                 # 一键还原全部调优
./tools/initkit.sh api status              # 调用本机 API 桥（需 INITKIT_API_TOKEN）
./tools/initkit.sh verify                  # 校验全部下载文件 SHA-256
```

所有命令支持 `--dry-run`，只打印将执行的指令。

---

## 目录结构

```
.
├── index.html / styles.css / app.js   # Apple 设计语言控制台（GitHub Pages 站点）
├── downloads/                          # 4 个上游 APK + 1 个本仓库构建 APK + 调优脚本
├── tools/
│   ├── build-apk.sh                    # ★ 本仓库：回编译 + zipalign + 签名
│   ├── fetch-assets.sh                 # ★ 原创：拉取上游二进制产物并校验
│   ├── onekey-adb.sh                   # ★ 原创：一键开启 ADB 5555
│   ├── initkit.sh                      # ★ 原创：统一命令行入口
│   └── dirtyinit-hw.sh                 # Kirin 990 运行时调优（18 个分支 / 14 个文档 action）
├── toolchain/                          # 上游 apktool 工程与工具链
│   ├── generators/                     # 12 个 keystone ARM64 payload 生成器与补丁脚本
│   ├── payloads/                       # 576 / 592 字节 payload bin
│   ├── apk_src/                        # apktool 反编译树（smali + res + lib）
│   ├── smali_patches/                  # Material 3 UI 补丁
│   ├── analysis/                       # 逆向分析脚本、help、dmesg
│   ├── binaries/                       # dirtyinit ELF
│   ├── sepolicy/                       # 参考 sepolicy
│   └── keystore/                       # 本地复现用 debug keystore
├── docs/
│   ├── PRIVILEGE-ESCALATION.md         # ★ 提权与 ADB payload 技术拆解
│   ├── BUILD.md                        # ★ 重新构建 APK / payload 的流程
│   ├── CHECKSUMS.sha256                # 全量 SHA-256
│   └── UPSTREAM-*.md                   # 上游原始 README
└── .github/workflows/pages-release.yml # 自动部署 Pages + 打 tag 时发布 Release
```

---

## 发行版对照

| 文件 | 定位 | SHA-256（前 16 位） |
|---|---|---|
| `dirtyinit_adb5555_combined.apk` | 二合一：一次点击完成 ADB 5555 + relay 收尾 | `eeb24586a7cb0443` |
| `dirtyinit_v2.0.apk` | 推荐：三页控制台 / 遥测 / 终端 / API 桥 | `bdff7b14b3a34d9e` |
| `dirtyinit_tools3.apk` | 经典单页面板（提权 + ADB + CPU/温控） | `4d7d2c22dac38aec` |
| `dirtyinit_initkit_v1.0.apk` | 本仓库重新构建：apktool 回编译 + v3 签名，功能同 Tools3 | `51da39832ab2a2bc` |
| `dirtyinit.apk` | 原版：EXECUTE EXPLOIT + EXTRACT CLI | `2a7515a60f4e6300` |
| `dirtyinit-hw.sh` | Kirin 990 调优后端脚本 | `750bde6bba8858f1` |

安装前请卸载官方原版 `com.dirty.init`（debug 签名冲突）。完整校验值见 `docs/CHECKSUMS.sha256`。

`dirtyinit_initkit_v1.0.apk` 的代码与资源与上游 `dirtyinit_tools3.apk` 一致（仅 AndroidManifest 因重新编译有差异），由 `toolchain/apk_src` 回编译、`zipalign` 对齐并用仓库内 debug keystore 签名，详见 `docs/BUILD.md`。

---

## 已验证环境

HONOR V30 PRO（OXF-AN10）· HarmonyOS 4.2.0 / Android 12 · kernel 5.10.43 aarch64 · Kirin 990 5G · SELinux enforcing。其他 Kirin 990 / HarmonyOS 4.2 机型属于「可尝试」。

同一次开机**只允许干净部署一种 payload**，混用可能读到被改过的 `libbase.so` 字节并触发 kernel panic；切换模式前请重启手机。重启后 ADB 5555 与 payload 均自动还原。

---

## 致谢与许可

底层页缓存提权原语、ARM64 payload、APK 构建与调优脚本版权归上游作者 **OxfordP（[@chenwentao123456](https://github.com/chenwentao123456)）** 所有，详见 [dirtyinit](https://github.com/chenwentao123456/dirtyinit) 与 [dirtyinit-tool](https://github.com/chenwentao123456/dirtyinit-tool)。InitKit 的控制台界面、一键脚本、统一 CLI 与文档整合为独立原创。

免责声明：本项目仅供自有设备的本地研究、测试与调优，使用者自行承担全部风险与法律责任。
