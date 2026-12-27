# 更新日志 (Changelog)

本项目遵循语义化版本号规范，记录 InitKit 客户端、工具链与网页控制台的重要变更。

---

## [v2.2.1] - 2026-12-27

### 修复 (Fixed)
- **修复「激活 Init Shell 通道（推荐首选）」点了之后永远连不上、界面一直停在“已激活 / 正在等待 init 触发”的问题**：
  - `InitShellClient` 的握手探针 `echo __DI_READY__` 之前**只在 `startIfNeeded()` 第一次调用时发一次**；`InitKitActivity.channelRetry` 每 2 秒调用 `startIfNeeded()`，但该方法开头 `if (started && !closed) return;` 直接空转，**探针一旦超时（15 s）或丢失，`initReady` 就永久为 false，再也不会重探**。新增 `ensureReady() / probeAsync()`，轮询器每轮都会重新握手（内部 1.5 s 节流），任何一条命令收到 `__D__` 终止符即视为通道可用。
  - 轮询改为**不再 2 分钟后放弃**：前 60 秒 2 秒一轮，之后 5 秒一轮，直到通道就绪或页面销毁。
  - 写端 `new FileOutputStream("/dev/di_in")` 在没有读端时会**永久阻塞**并把整条写线程卡死（后续命令包括重连探针全排在队列里）。现在写命令放到独立线程并限时 4 s，超时按「通道未就绪」报错后继续下一轮。
  - 用 `generation` 会话号替代可被重置的 `closed` 布尔量：`reconnect()` / `close()` 之后旧的读、写线程立即失效，不再出现“重连一次 = 两套线程同时读写同一个 FIFO”。
  - 命令超时由主线程 `Handler` 改到写线程内按 deadline 计算，避免主线程回调与后台状态打架。
- **界面状态不再误报**：通道 payload 部署完成后显示琥珀色「已部署 · 待触发」，只有真正握手成功（`__DI_READY__` 回显）才切成绿色「已激活」。
- **部署 20 秒仍无 `/dev/di_in|/dev/di_out` 时给出可执行的诊断提示**（锁屏亮屏 / 开关飞行模式触发 init 日志；`getenforce` 是否仍为 Enforcing）。
- **`app_src/assets/payload_chan.bin` 容错**：原 shellcode 在 `openat("/sys/fs/selinux/enforce", O_WRONLY)` 失败时直接 `tbnz w0,#31 → restore` 返回，既不建 FIFO 也不写 `/dev/.dch` 标记，通道永远出不来且毫无日志。已把该分支改成失败时跳过 `write("0")` 继续 `clone + execve("/system/bin/sh", ...)`（偏移 `0x4C`：`b7f803e0` → `b7f80140`），`setenforce` 被内核/策略锁定的设备上至少能把通道进程拉起来。

### 新增 / 优化 (Added / Changed)
- **启动「使用前提示」弹窗新增「不再提示」按钮**：点一下即写入偏好（`startup_tip=false`），下次启动直接跳过弹窗进入「远程公告 → 检查更新」流程；弹窗文案同步说明重新开启路径。设置页新增「启动时显示使用提示」开关，可随时恢复。
- **远程公告弹窗新增「不再提示」**：按公告 `id` 记忆（`notice_dismissed_id`），同一条公告不再重复弹出；公告内容更新（id 变化）后会重新提示。设置页「安全与关于」显示当前屏蔽的公告 id，并提供「恢复提示」一键清除。
- **「关于」页面重做**：独立「关于 InitKit」卡片 —— 标题 + `v2.2.1 · 中文融合版` 徽标 + 版本/包名/架构/作者/仓库 信息行、特别鸣谢段落、2×2 链接按钮（项目仓库 / 更新日志 / 致谢上游 / 上游工具链）、Release 下载 / 复制版本信息，以及底部声明文案；`RemoteService` 新增 `RELEASES_URL` / `CHANGELOG_URL` / `ISSUES_URL`，UA 更新为 `InitKit-Android/2.2.1`。
- 新增 `InitKitActivity.APP_BUILD = "20261227"` 构建号，关于页版本行显示 `v2.2.1 (build 20261227)`。

---

## [v2.2.0] - 2026-12-27

### 修复 (Fixed)
- **修复激活 Init Shell 通道后无法正常使用的问题**：
  - 重写 `InitShellClient` 命名管道（FIFO）读写机制：`/dev/di_out` 改用 `O_RDWR` 模式读取（附带 EOF 自动重开兜底），彻底解决单条命令后读端遇 EOF 永久退出的问题；`/dev/di_in` 改为按命令开闭写入，避免 `EPIPE`。
  - 新增部署后每 2 秒持续自动探测重连（最长 2 分钟），并在控制台顶部新增 **「重连通道」** 手动探测按钮。
- **修复工具箱脚本路径报错**：受限模式或 `/data/local/tmp` 不可写时自动回退执行应用内已释放的 `dirtyinit-hw.sh`，不再出现 `No such file or directory`。

### 新增 (Added)
- **启动三段式弹窗体验**（顺序串联不重叠）：
  1. **使用前安全警告**：启动时弹窗提醒设备授权、单次开机单模块原则与发热风险，同意后方可进入。
  2. **远程公告拉取与解析**：自动从仓库 [`txt/notice.txt`](txt/notice.txt) 拉取并解析 `title` / `date` / 正文内容弹窗展示（设置页可随时手动「查看最新公告」）。
  3. **GitHub 自动检查更新**：自动请求 GitHub Releases API 对比语义化版本号，发现新版本时弹窗展示更新日志并提供直接下载 APK / 打开 Release 页面按钮（设置页可随时「检查 GitHub 更新」）。
- **关于页面完善**：在「设置 → 关于」中添加作者 **Nekomi (@nekomi66)**、本项目仓库链接（`nekomi66/initkit`）及对上游开源项目 **OxfordP (@chenwentao123456)** 的特别鸣谢与快捷跳转按钮。

---

## [v2.1.0] - 2026-12-26

### 修复 (Fixed)
- **彻底修复原 v2.0 打开即闪退问题**：
  - 定位并修复原 `dirtyinit_v2.0.apk` 中 `classes.dex` 与 `classes2.dex` 的 Adler32 校验和及 SHA-1 损坏问题，确保 Android ART 正常加载。
  - 修复 `WindowInsets.Type` 与 `WindowInsetsController` 在 Android 9 / 10（API 28–29）未做版本兼容判断导致的启动崩溃。
  - 增加字体加载、系统节点读取、本地 API 端口占用等全链路异常兜底防护。

### 新增 (Added)
- **应用更名与全新图标**：应用正式更名为 **InitKit**，全新设计深空蓝青/紫霓虹电路核心风格图标，适配 Android 自适应图标（`mipmap-anydpi-v26`）及全分辨率 PNG（`mdpi` ~ `xxxhdpi`），并同步更新网页控制台 Favicon。
- **真正合一的「工具箱」页面**：
  - 将 `dirtyinit-hw.sh` 完整打包进 APK 资产并自动部署至 `/data/local/tmp/`，提供一键 **狂暴模式 (Beast)**、**调度加速 (Turbo)** 与 **一键全部还原 (Restore)**。
  - 完整整合原 **Tools3 三簇 CPU 自定义锁频器**（小核 / 中核 / 大核最小与最大频率独立调节并一键下发）。
  - 集成综合硬件体检、温控深度管理、内存与 VM 优化、触控升频响应、CPU 调度器切换（`performance` / `schedutil` / `powersave`）、SELinux 运行时查看与切换。
  - 保留底层模块直写（关闭温控 / 恢复温控 / 全核满频）与一键提取 CLI / 脚本功能。
- **本地 API 桥新增 `/hw` 接口**：支持通过本地 HTTP API 直接触发 `dirtyinit-hw.sh` 调优动作，并在设置页提供一键复制 `curl` 测试命令。
- **防误触安全保护**：新增「切换模块前二次确认」开关，避免同次开机混用不同模块引发系统异常。
- **原生 Android SDK 构建脚本**：新增 `tools/build-v2-apk.sh`，支持零 `apktool` 依赖编译打包，并自动执行 `zipalign -p 4`、`apksigner verify` 与全部 DEX `dexdump` 完整性校验。

### 优化 (Changed)
- **100% 简体中文化**：控制台、工具箱、终端、设置、状态提示、弹窗与日志提示全部重构为地道简体中文。
- **全新四页 Bento 现代界面**：重构为「控制台 / 工具箱 / 终端 / 设置」四页布局与悬浮底部导航栏，支持 **深色 / 浅色主题** 一键即时切换。
- **终端体验升级**：新增中文快捷命令胶囊栏、历史命令回溯（`↑`）、一键复制/清屏与可调字号。
- **发行物同步**：发布 `downloads/InitKit_v2.1.apk`，并同步覆盖修复 `downloads/dirtyinit_v2.0.apk`，更新 `index.html`、`README.md` 与 `docs/CHECKSUMS.sha256`。

---

## [v1.0.0] - 初始基线

- 融合上游 `dirtyinit` 站点源码、发行物 APK、`dirtyinit-tool` 工具链与 `dirtyinit-hw.sh` 调优脚本。
- 新增 Apple 风格网页交互控制台（`index.html` / `styles.css` / `app.js`）。
- 新增桌面端一键无线 ADB 5555 脚本（`tools/onekey-adb.sh`）与统一 CLI（`tools/initkit.sh`）。
- 新增 `tools/build-apk.sh` 回编译脚本与 `dirtyinit_initkit_v1.0.apk`。
