#!/usr/bin/env bash
# ==============================================================================
# InitKit · 一键开启 ADB 5555
# ------------------------------------------------------------------------------
# 通过触发已部署的 DirtyInit payload，自动完成：
#   唤醒部署 → 等待 service.adb.tcp.port=5555 → 探测手机 IP → adb connect → 验证
#
# 重要前提（务必阅读）：
#   普通 adb shell 本身没有页缓存写入能力，无法独立完成提权。
#   本脚本负责「一键串联」：由 DirtyInit App 内的 ARM64 payload 在 init 域
#   向 /dev/socket/property_service 写入 service.adb.tcp.port=5555 与
#   ctl.restart=adbd，随后由本脚本完成连接与验证。
#   首次使用请先安装 APK（--apk）并解锁屏幕完成一次部署。
#
# 安全约束：
#   - 仅用于自有设备的本地研究；同一次开机只干净部署一种 payload，换模式请先重启。
#   - 不写 /system、不解锁 BL、不刷 boot；重启后 5555 与 payload 自动还原。
# ==============================================================================

set -euo pipefail

VERSION="1.0.0"
PORT=5555
TIMEOUT=45
SERIAL=""
IP=""
APK=""
ACTIVITY="auto"
NO_CONNECT=0
DRY_RUN=0

C_RESET=$'\033[0m'
C_BOLD=$'\033[1m'
C_BLUE=$'\033[0;34m'
C_GREEN=$'\033[0;32m'
C_YELLOW=$'\033[0;33m'
C_RED=$'\033[0;31m'
C_DIM=$'\033[2m'

say()  { printf '%s\n' "$*"; }
info() { printf '  %s•%s %s\n' "$C_BLUE" "$C_RESET" "$*"; }
ok()   { printf '  %s✓%s %s\n' "$C_GREEN" "$C_RESET" "$*"; }
warn() { printf '  %s!%s %s\n' "$C_YELLOW" "$C_RESET" "$*"; }
die()  { printf '  %s✗%s %s\n' "$C_RED" "$C_RESET" "$*" >&2; exit 1; }
dim()  { printf '  %s%s%s\n' "$C_DIM" "$*" "$C_RESET"; }

usage() {
  cat <<EOF
${C_BOLD}InitKit · 一键开启 ADB 5555${C_RESET}  v${VERSION}

用法:
  ./onekey-adb.sh [选项]

选项:
  --ip <地址>        指定手机局域网 IP（缺省自动从 wlan0 探测）
  --port <端口>      目标 ADB TCP 端口（默认 5555）
  --serial <序列号>  指定 USB 连接的设备序列号（多设备时必填）
  --apk <文件>       先安装指定 APK（debug 签名，安装前需卸载原版 com.dirty.init）
  --activity <名称>  指定入口 Activity：auto | MainActivity | DirtyInitActivity
  --timeout <秒>     等待属性生效的超时时间（默认 45）
  --no-connect       只完成设备侧开启，不执行 adb connect
  --dry-run          仅打印将执行的命令，不真正执行
  -h, --help         显示帮助

示例:
  ./onekey-adb.sh --dry-run                    # 预览完整流程
  ./onekey-adb.sh --apk downloads/dirtyinit_adb5555_combined.apk
  ./onekey-adb.sh --ip 192.168.1.23 --serial R58M1234567
EOF
}

while [ $# -gt 0 ]; do
  case "$1" in
    --ip)          IP="${2:-}"; shift 2 ;;
    --port)        PORT="${2:-}"; shift 2 ;;
    --serial)      SERIAL="${2:-}"; shift 2 ;;
    --apk)         APK="${2:-}"; shift 2 ;;
    --activity)    ACTIVITY="${2:-}"; shift 2 ;;
    --timeout)     TIMEOUT="${2:-}"; shift 2 ;;
    --no-connect)  NO_CONNECT=1; shift ;;
    --dry-run)     DRY_RUN=1; shift ;;
    -h|--help)     usage; exit 0 ;;
    *)             die "未知参数: $1（用 --help 查看用法）" ;;
  esac
done

[[ "$PORT" =~ ^[0-9]+$ ]] && [ "$PORT" -ge 1024 ] && [ "$PORT" -le 65535 ] || die "端口不合法: $PORT"
[[ "$TIMEOUT" =~ ^[0-9]+$ ]] && [ "$TIMEOUT" -ge 5 ] || die "超时时间不合法: $TIMEOUT"
case "$ACTIVITY" in auto|MainActivity|DirtyInitActivity) ;; *) die "activity 不合法: $ACTIVITY" ;; esac

adb_cmd() {
  if [ "$DRY_RUN" -eq 1 ]; then
    printf '  %s$%s adb%s %s\n' "$C_DIM" "$C_RESET" "${SERIAL:+ -s $SERIAL}" "$*"
  else
    adb ${SERIAL:+-s "$SERIAL"} "$@"
  fi
}

banner() {
  say ""
  say "${C_BOLD}  ┌────────────────────────────────────────────────────────┐${C_RESET}"
  say "${C_BOLD}  │  InitKit  ·  One-Key ADB ${PORT}                          │${C_RESET}"
  say "${C_BOLD}  └────────────────────────────────────────────────────────┘${C_RESET}"
  say ""
  warn "仅用于自有已授权设备；执行前请解锁屏幕、保持亮屏。"
  warn "同一次开机只能干净部署一种 payload；若曾混用请先重启手机。"
  say ""
}

banner

# 1. 检查 adb 与设备
if [ "$DRY_RUN" -eq 0 ]; then
  command -v adb >/dev/null 2>&1 || die "未找到 adb，请先安装 Android Platform Tools"
  mapfile -t DEVICES < <(adb devices | awk 'NR>1 && $2=="device" {print $1}')
  if [ ${#DEVICES[@]} -eq 0 ]; then
    die "没有已授权的 adb 设备，请用 USB 连接并允许 USB 调试"
  fi
  if [ -z "$SERIAL" ]; then
    [ ${#DEVICES[@]} -eq 1 ] || die "检测到多台设备，请用 --serial 指定：${DEVICES[*]}"
    SERIAL="${DEVICES[0]}"
  fi
  ok "已连接设备: $SERIAL"
else
  info "[dry-run] 将检查 adb 与设备连接状态"
fi

# 2. 可选安装 APK
if [ -n "$APK" ]; then
  [ -f "$APK" ] || die "APK 不存在: $APK"
  say ""
  info "安装 APK: $APK"
  warn "debug 签名与官方原版不同，若提示签名冲突请先卸载 com.dirty.init"
  adb_cmd install -r "$APK" || die "APK 安装失败"
  ok "安装完成"
fi

# 3. 触发 payload 部署
say ""
info "触发 DirtyInit payload 部署..."

trigger_activity() {
  local act="$1"
  adb_cmd shell am start -n "com.dirty.init/.${act}" --ez autorun true
}

if [ "$ACTIVITY" != "auto" ]; then
  trigger_activity "$ACTIVITY" || die "启动 $ACTIVITY 失败"
else
  if [ "$DRY_RUN" -eq 1 ]; then
    printf '  %s$%s adb%s shell am start -n com.dirty.init/.MainActivity --ez autorun true\n' "$C_DIM" "$C_RESET" "${SERIAL:+ -s $SERIAL}"
    dim "  (若返回 Activity not found，则回退到 .DirtyInitActivity)"
  else
    if ! adb -s "$SERIAL" shell am start -n com.dirty.init/.MainActivity --ez autorun true >/dev/null 2>&1; then
      info "回退旧版入口 .DirtyInitActivity"
      adb -s "$SERIAL" shell am start -n com.dirty.init/.DirtyInitActivity --ez autorun true >/dev/null \
        || die "无法启动 DirtyInit，请确认已安装 APK 并解锁屏幕"
    fi
  fi
fi
ok "部署意图已投递"

# 4. 轮询属性与端口
say ""
info "等待 init payload 写入 service.adb.tcp.port=${PORT}（最长 ${TIMEOUT}s）..."

if [ "$DRY_RUN" -eq 0 ]; then
  ELAPSED=0
  READY=0
  while [ "$ELAPSED" -lt "$TIMEOUT" ]; do
    CUR="$(adb -s "$SERIAL" shell getprop service.adb.tcp.port 2>/dev/null | tr -d '\r\n[:space:]' || true)"
    if [ "$CUR" = "$PORT" ]; then
      READY=1
      break
    fi
    sleep 1
    ELAPSED=$((ELAPSED + 1))
    if [ $((ELAPSED % 5)) -eq 0 ]; then
      dim "  已等待 ${ELAPSED}s · 当前 service.adb.tcp.port=${CUR:-<空>}"
    fi
  done
  [ "$READY" -eq 1 ] || die "超时未检测到 service.adb.tcp.port=${PORT}；请确认屏幕已解锁、同一次开机未混用 payload，必要时重启后重试"
  ok "属性已生效: service.adb.tcp.port=${PORT}"
  if adb -s "$SERIAL" shell netstat -tln 2>/dev/null | grep -q ":${PORT} "; then
    ok "adbd 已监听 TCP ${PORT}"
  else
    warn "未从 netstat 读到 :${PORT}，可稍等 2-3 秒再连接"
  fi
else
  printf '  %s$%s adb%s shell getprop service.adb.tcp.port   # 期望: %s\n' "$C_DIM" "$C_RESET" "${SERIAL:+ -s $SERIAL}" "$PORT"
fi

# 5. 探测手机 IP（若未指定）
if [ "$NO_CONNECT" -eq 0 ]; then
  if [ -z "$IP" ]; then
    if [ "$DRY_RUN" -eq 0 ]; then
      IP="$(adb -s "$SERIAL" shell ip -4 addr show wlan0 2>/dev/null | awk '/inet / {split($2,a,"/"); print a[1]; exit}' | tr -d '\r' || true)"
      if [ -z "$IP" ]; then
        IP="$(adb -s "$SERIAL" shell getprop dhcp.wlan0.ipaddress 2>/dev/null | tr -d '\r\n' || true)"
      fi
    else
      IP="<自动探测的手机 IP>"
    fi
  fi
  [ -n "$IP" ] || die "无法探测手机 IP，请连接 Wi-Fi 或使用 --ip 手动指定"

  say ""
  info "无线连接 ${IP}:${PORT}"
  if [ "$DRY_RUN" -eq 0 ]; then
    adb connect "${IP}:${PORT}" || die "adb connect 失败，请确认手机与电脑在同一局域网"
  else
    dim "\$ adb connect ${IP}:${PORT}"
  fi
  ok "ADB over TCP 已就绪"

  # 6. 验证 init shell
  say ""
  info "验证 init 域 relay（可选）..."
  if [ "$DRY_RUN" -eq 0 ]; then
    OUT="$(adb -s "${IP}:${PORT}" shell /data/local/tmp/dirtyinit id 2>/dev/null | tr -d '\r' || true)"
    if [ -n "$OUT" ]; then
      ok "$OUT"
    else
      warn "未检测到 /data/local/tmp/dirtyinit relay；若使用的是二合一 ADB payload 属正常现象，重启后重新部署 relay 版即可"
    fi
  else
    dim "\$ adb -s ${IP}:${PORT} shell /data/local/tmp/dirtyinit id"
  fi
fi

say ""
say "${C_BOLD}${C_GREEN}  完成。${C_RESET}"
dim "  断开无线连接: adb disconnect ${IP}:${PORT}"
dim "  还原运行时改动: 重启手机（service.adb.tcp.port 与 payload 均不持久）"
say ""
