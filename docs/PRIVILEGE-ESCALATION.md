# 提权链路与 ADB 5555 原理拆解

本文依据 `dirtyinit-tool` 中的 `generators/`、`analysis/di_help.txt` 与上游下载站说明整理，供自有设备研究时理解「为什么一键 ADB 能生效」以及「哪些边界不能越」。

## 1. 总体路径

```
App（普通应用权限）
  └─ IpSecManager 路径触发 libbase.so 页缓存 16 字节可控写
       └─ ~LogMessage 只读代码页被替换为一次性跳转
            └─ init（PID 1, uid=0, u:r:init:s0）执行 ARM64 shellcode
                 ├─ ADB 分支 → /dev/socket/property_service → adbd 5555
                 └─ Relay 分支 → /data/local/tmp/dirtyinit → init shell
```

关键设备常量（Kirin 990 / HarmonyOS 4.2 / Android 12 / kernel 5.10.43）：

| 项 | 值 |
|---|---|
| `libbase.so` SHA-256 | `16db270d68dc2f163980668a1bdf388e5dfb656cd9258c7a1afbeec01518f294` |
| `_ZN7android4base10LogMessageD1Ev` | `0x14e20`（size 828） |
| `__system_property_set@plt` | `0x38810` |
| 上游 banner 漏洞编号 | `CVE-2026-43284` |

## 2. Payload 布局约定

`gen_payload.py` 头注释规定了 APK 打补丁器要求的 0x240 字节固定布局：

```
[0x000..0x00F]  entry stub（phase 3 原样拷贝）
[0x010..0x1F7]  code + literals
[0x1F8..0x203]  register restore (ldp x21,x22 / x19,x20 / x0,x30)
[0x204..0x217]  由 APK 填写原始 prologue
[0x218]         由 APK 填写 B-to-epilogue
[0x21C..0x23F]  padding
```

所有分支均为位置无关 ARM64 shellcode，用 `keystone-engine` 汇编生成；`toolchain/payloads/` 中保留了 12 个已生成 bin（576 / 592 字节）。

## 3. ADB 5555 分支如何工作

`toolchain/generators/gen_payload_props.py` 中 `VARIANTS["adb"]` 的核心是两条属性消息：

```
marker = "/dev/.daa"        # O_CREAT|O_EXCL 一次性标记，避免重复触发
wire(b"service.adb.tcp.port", b"5555")
wire(b"ctl.restart",         b"adbd")
```

`wire()` 按 Android `property_service` 的协议打包：

```
struct { uint32 msg = 0x00020001; uint32 name_len; char name[]; uint32 val_len; char val[]; }
```

shellcode 在 init 域先检查自身 PID 为 1、UID 为 0，创建一次性 marker，随后 `connect()` 到 AF_UNIX 地址 `/dev/socket/property_service`，依次 send 两条消息，最后恢复寄存器并返回原执行流。init 收到 `ctl.restart=adbd` 后重启 adbd，adbd 读取 `service.adb.tcp.port=5555` 并开始监听 `[::]:5555`。

`gen_payload.py` 的 ADB 变体采用 fork 路线（init 内 fork，子进程发 3 条消息 `service.adb.tcp.port=5555`、`ctl.stop=adbd`、`ctl.start=adbd`，一次性 marker `/dev/.adb55`），父进程沿原始 restore 路径返回。

### 为什么是「二合一」

同一次开机中页缓存只干净一次。如果先执行 relay 部署再点 `ENABLE ADB 5555`（或相反），第二次可能读到被改过的 `libbase.so` 字节，导致 relay 构造失效甚至 kernel panic。二合一 APK 的做法是：**先注入 ADB payload，再用「直接返回」版 relay payload 收尾**，从而在一次开机内同时获得 ADB 5555 与可用 relay。

## 4. Relay 与 init shell

Relay 分支把 `dirtyinit` ELF 投放到 `/data/local/tmp/`，并建立 `u:r:init:s0` 的 raw syscall relay。执行 `adb shell /data/local/tmp/dirtyinit id` 得到：

```
uid=0(root) gid=0(root) context=u:r:init:s0
```

`analysis/di_help.txt` 列出 159 个内建命令，涵盖文件操作、文本处理、SELinux、网络、块设备、文件系统管理，以及两个高级能力：

- `dexec`：通过写 `/proc/self/attr/exec` 并 `CLONE_VFORK` 向非 zygote 域（tee / installd / vold / netd / vendor_modprobe 等）做域转换执行；init 自身没有 `execute_no_trans`，因此任何 exec 都会发生域转换。
- `overlay`：从 init 直接以 OverlayFS 挂载可写层到 `/system` 等只读分区，写入落在 `/data`，重启后需重新 `overlay setup`。

## 5. 可逆性与风险边界

- **零持久系统改动**：不写 `/system`、不动分区、不解锁 BL、不刷 boot；payload 与 `service.adb.tcp.port` 均为运行时状态，重启完全还原。
- **一次性页缓存**：同一次开机不得混用 payload；切换模式先重启。
- **KernelSU 不可行**：`CONFIG_MODULE_SIG_FORCE=y` + 华为签名私钥 + `MODVERSIONS=y`，BL 锁定且 verity 开启。
- **调优回滚**：`tools/dirtyinit-hw.sh` 写值前备份原值到备份目录，`restore` 恢复；`beast` 会关闭温控，满载有发热与电池损耗风险。
- **本地 API 桥**：v2.00 可选功能，默认关闭，仅监听 `127.0.0.1` 且需 Bearer Token。
