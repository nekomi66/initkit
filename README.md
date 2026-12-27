<p align="center">
  <img src="assets/initkit-icon.png" alt="InitKit Logo" width="108" height="108" style="border-radius: 24px;" />
</p>

<h1 align="center">InitKit</h1>

<p align="center">
  <strong>全中文 Android 一体化系统调试、硬件调优与本地终端控制台</strong><br/>
  集成 Init Shell 通道 · 无线 ADB 5555 · Kirin 990 硬件工具箱 · Tools3 三簇锁频 · 内置终端 · 本地 API 桥
</p>

<p align="center">
  <a href="downloads/InitKit_v2.2.apk"><strong>下载 InitKit v2.2.0 APK</strong></a> ·
  <a href="CHANGELOG.md">更新日志</a> ·
  <a href="txt/notice.txt">远程公告</a> ·
  <a href="docs/BUILD.md">构建说明</a> ·
  <a href="docs/CHECKSUMS.sha256">SHA-256 校验清单</a>
</p>

---

## 项目简介

**InitKit** 是一个面向自有已授权设备（已实测 HONOR V30 PRO / Kirin 990 5G / HarmonyOS 4.2 / Android 12）的开源融合工具套件，包含：

- **InitKit v2.1 中文融合版 Android 客户端**（[`downloads/InitKit_v2.1.apk`](downloads/InitKit_v2.1.apk)）：彻底修复原 v2.0 DEX 校验损坏导致的启动闪退，将原分散在多个 APK 与脚本中的能力完整整合进一个全中文、支持深浅色主题的现代四页控制台。
- **网页交互控制台**（[`index.html`](index.html)）：可直接通过 GitHub Pages 访问，提供版本下载、命令实时生成、提权与调试流程说明。
- **桌面端自动化脚本与统一 CLI**（[`tools/initkit.sh`](tools/initkit.sh)、[`tools/onekey-adb.sh`](tools/onekey-adb.sh)）：一行命令完成无线 ADB 5555、状态检查、调优部署与一键还原。
- **完整可复现构建工程**（[`app_src/`](app_src/) + [`tools/build-v2-apk.sh`](tools/build-v2-apk.sh)）：基于原生 Android SDK（`aapt2` + `javac` + `d8` + `zipalign` + `apksigner`），零第三方依赖，一键编译签名并自动校验全部 DEX 与签名。

> **免责声明**：本项目仅供**自有已授权设备**的本地研究、测试与系统调优使用。所有调优修改均为运行时生效，重启设备后自动还原；请勿用于任何未授权设备，使用风险自负。

---

## 核心特性（v2.1 中文融合版）

### 1. 控制台（总览与一键部署）
- **实时状态总览**：展示当前通道状态、进度条、SELinux 模式、无线 ADB 端口、机型与内核版本。
- **2×2 实时遥测**：动态刷新 CPU 大/中/小核频率、设备温度、电池电量与充电状态、内存占用。
- **核心模块一键部署**：支持激活 Init Shell 通道、开启无线 ADB 5555、一键提取 CLI 与调优脚本至 `/data/local/tmp/`、经典 Relay 与 BT 扩展模式。

### 2. 工具箱（全功能硬件调优合一）
- **一键场景预设**（内置 `dirtyinit-hw.sh`）：
  - **狂暴模式 (Beast)**：停温控 + 锁最高频 + 内存 VM 优化 + 触控升频
  - **调度加速 (Turbo)**：schedutil 零延迟升频
  - **全部还原 (Restore)**：撤销脚本全部运行时改动
- **CPU 三簇自定义锁频器**：融合原 Tools3 能力，支持小核（Policy 0）、中核（Policy 1）、大核（Policy 2）独立设置最小/最大频率并一键下发。
- **底层模块直写**：无需 Shell 通道也可直接下发关闭温控、恢复温控与全核满频。
- **Kirin 990 硬件工具集**：综合硬件体检、温控深度管理、内存与 VM 优化、触控响应调优、CPU 调度器切换（`performance` / `schedutil` / `powersave`）、SELinux 运行时状态查看与切换。

### 3. 内置终端
- 支持 **Init Root Shell**（`/dev/di_in` ↔ `/dev/di_out`）与 **本机 Shell**（`/system/bin/sh`）一键切换。
- 内置中文快捷命令胶囊（身份 `id`、SELinux、ADB 端口、内核信息、CPU 频率、硬件体检、通道文件）、历史命令回溯、JetBrains Mono 等宽字体、字号调节与一键复制/清屏。

### 4. 设置与本地 API 桥
- **深色 / 浅色模式**实时切换、保持屏幕常亮、终端字号调节、切换模块前防误触二次确认。
- **本地 HTTP API 桥**（仅监听 `127.0.0.1`，需 24 位随机 Bearer Token 鉴权）：
  - `GET /ping` · `GET /status`
  - `POST /exec`（执行 Shell 命令）
  - `POST /deploy`（触发模块部署）
  - `POST /hw`（调用 `dirtyinit-hw.sh` 硬件调优动作）
  - 支持页面内修改端口、轮换 Token 及一键复制 `curl` 测试命令。

---

## 快速开始

### 安装客户端
```bash
# 如之前安装过旧版且签名不同，建议先卸载旧版
adb uninstall com.dirty.init

# 安装 InitKit v2.1 中文融合版
adb install -r downloads/InitKit_v2.1.apk
```

### 桌面端一键脚本
```bash
./tools/onekey-adb.sh --dry-run            # 预览一键 ADB 5555 流程
./tools/initkit.sh status                  # 查看设备 / ADB 5555 / 通道状态
./tools/initkit.sh tune beast              # 推送并运行狂暴模式调优
./tools/initkit.sh restore                 # 一键还原全部调优
./tools/initkit.sh verify                  # 校验全部发行物 SHA-256
```

### 从源码一键复现构建
需安装 Android SDK（`build-tools/35.0.0`、`platforms/android-35`）、JDK 11+ 与 Python 3：
```bash
./tools/build-v2-apk.sh InitKit_v2.1.apk
```
脚本会自动完成资源编译、Java 编译、DEX 打包与校验和修复、`zipalign -p 4` 对齐、APK 签名及 `dexdump` / `apksigner` 完整性校验。

---

## 发行物清单

| 文件 | 说明 | SHA-256（前 16 位） |
|---|---|---|
| [`InitKit_v2.1.apk`](downloads/InitKit_v2.1.apk) | **最新推荐**：全中文四页融合版（修复 2.0 闪退 + 工具箱 + 三簇锁频 + 终端 + API 桥 + 新图标） | `fb4cdef0ec4e0842` |
| [`dirtyinit_v2.0.apk`](downloads/dirtyinit_v2.0.apk) | 兼容旧链接，已同步替换为 InitKit v2.1 修复版 | `fb4cdef0ec4e0842` |
| [`dirtyinit_adb5555_combined.apk`](downloads/dirtyinit_adb5555_combined.apk) | 历史版本：二合一 ADB 5555 + Relay | `eeb24586a7cb0443` |
| [`dirtyinit_tools3.apk`](downloads/dirtyinit_tools3.apk) | 历史版本：经典单页面板（提权 + ADB + CPU/温控） | `4d7d2c22dac38aec` |
| [`dirtyinit_initkit_v1.0.apk`](downloads/dirtyinit_initkit_v1.0.apk) | 历史版本：v1.0 apktool 重建版 | `51da39832ab2a2bc` |
| [`dirtyinit.apk`](downloads/dirtyinit.apk) | 上游原版：基础部署 + CLI 提取 | `2a7515a60f4e6300` |
| [`dirtyinit-hw.sh`](downloads/dirtyinit-hw.sh) | Kirin 990 硬件调优独立脚本（已内置于 v2.1 APK） | `750bde6bba8858f1` |

完整哈希校验值见 [`docs/CHECKSUMS.sha256`](docs/CHECKSUMS.sha256)。

---

## 仓库目录结构

```text
.
├── app_src/                  # InitKit v2.1 原生 Android 源码、资源、自适应图标与内置资产
├── tools/
│   ├── build-v2-apk.sh       # ★ InitKit v2.1 一键编译 + 校验 + 签名脚本
│   ├── build-apk.sh          # 旧版 apktool 回编译脚本
│   ├── initkit.sh            # 桌面端统一 CLI
│   ├── onekey-adb.sh         # 一键无线 ADB 5555 脚本
│   └── dirtyinit-hw.sh       # Kirin 990 硬件调优后端脚本
├── downloads/                # 各版本 APK 发行物与使用说明
├── toolchain/                # 上游分析工具、payload 生成器与历史反编译参考
├── docs/                     # 技术文档、构建说明与 SHA-256 校验清单
├── index.html / app.js / styles.css  # 网页交互控制台（GitHub Pages）
├── CHANGELOG.md              # 版本更新日志
└── README.md                 # 项目说明
```

---

## 致谢与声明

底层原语、ARM64 payload、原始工具链与调优脚本基础源自上游作者 **OxfordP（[@chenwentao123456](https://github.com/chenwentao123456)）** 的开源工作（[dirtyinit](https://github.com/chenwentao123456/dirtyinit) / [dirtyinit-tool](https://github.com/chenwentao123456/dirtyinit-tool)）。InitKit v2.1 的闪退修复、全新四页中文融合客户端、自适应图标、工具箱整合、原生 SDK 构建链与网页控制台由本仓库独立重构维护。
