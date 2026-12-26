#!/usr/bin/env bash
# ==============================================================================
# InitKit · 统一命令行入口
# ------------------------------------------------------------------------------
# 把下载产物、一键 ADB、init shell、硬件调优、本地 API 桥、校验检查收在一个命令里。
# 仅用于自有设备的本地研究，执行命令前请确认已解锁屏幕与 USB 调试授权。
# ==============================================================================

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="1.0.0"
DRY_RUN=0
SERIAL=""

C_BOLD=$'\033[1m'; C_BLUE=$'\033[0;34m'; C_GREEN=$'\033[0;32m'
C_YELLOW=$'\033[0;33m'; C_RED=$'\033[0;31m'; C_DIM=$'\033[2m'; C_RESET=$'\033[0m'

ok()   { printf '  %s✓%s %s\n' "$C_GREEN" "$C_RESET" "$*"; }
info() { printf '  %s•%s %s\n' "$C_BLUE" "$C_RESET" "$*"; }
warn() { printf '  %s!%s %s\n' "$C_YELLOW" "$C_RESET" "$*"; }
die()  { printf '  %s✗%s %s\n' "$C_RED" "$C_RESET" "$*" >&2; exit 1; }
run()  {
  if [ "$DRY_RUN" -eq 1 ]; then
    printf '  %s$%s %s\n' "$C_DIM" "$C_RESET" "$*"
  else
    "$@"
  fi
}
adb_wrap() {
  if [ "$DRY_RUN" -eq 1 ]; then
    printf '  %s$%s adb%s %s\n' "$C_DIM" "$C_RESET" "${SERIAL:+ -s $SERIAL}" "$*"
  else
    adb ${SERIAL:+-s "$SERIAL"} "$@"
  fi
}
relay_cmd() {
  # 通过 /data/local/tmp/dirtyinit 在 init 域执行命令
  adb_wrap shell /data/local/tmp/dirtyinit "$@"
}

usage() {
  cat <<EOF
${C_BOLD}InitKit v${VERSION}${C_RESET} · DirtyInit 融合工具套件

用法:
  ./tools/initkit.sh [--dry-run] [--serial SERIAL] <命令> [参数]

全局选项:
  --dry-run          只打印将要执行的命令
  --serial <序列号>  指定 adb 设备

命令:
  adb [IP] [PORT]          一键开启 ADB 5555（调用 tools/onekey-adb.sh）
  deploy [v2|tools3|adb]   触发对应版本的 payload 部署
  shell <命令...>          通过 init relay 执行命令（如 id / getenforce）
  status                   查看设备属性、5555 监听与 relay 身份
  tune <action> [参数]     在 init 域执行 dirtyinit-hw.sh 调优 action
  restore                  一键还原全部硬件调优
  api <ping|status|deploy|exec> [JSON]  调用设备本机 API 桥（需 Token）
  fetch                    从上游拉取二进制发行物并校验 SHA-256
  verify                   校验 downloads/ 下全部文件的 SHA-256
  list                     列出整合的版本与工具链目录
  help                     显示本帮助

示例:
  ./tools/initkit.sh --dry-run adb
  ./tools/initkit.sh adb 192.168.1.23 5555
  ./tools/initkit.sh shell id
  ./tools/initkit.sh tune beast
  ./tools/initkit.sh restore
  ./tools/initkit.sh verify

安全提示:
  同一次开机只允许干净部署一种 payload；换模式请先重启手机。
  本工具不写 /system、不解锁 BL，重启即还原运行时改动。
  仅限自有已授权设备的研究与调优。
EOF
}

while [ $# -gt 0 ]; do
  case "$1" in
    --dry-run)     DRY_RUN=1; shift ;;
    --serial)      SERIAL="${2:-}"; shift 2 ;;
    -h|--help|help) usage; exit 0 ;;
    *)             break ;;
  esac
done

[ $# -ge 1 ] || { usage; exit 0; }
CMD="$1"; shift

case "$CMD" in
  adb)
    ARGS=()
    [ "$DRY_RUN" -eq 1 ] && ARGS+=(--dry-run)
    [ -n "$SERIAL" ] && ARGS+=(--serial "$SERIAL")
    [ $# -ge 1 ] && ARGS+=(--ip "$1")
    [ $# -ge 2 ] && ARGS+=(--port "$2")
    run bash "$ROOT/tools/onekey-adb.sh" "${ARGS[@]}"
    ;;

  deploy)
    MODE="${1:-v2}"
    case "$MODE" in
      v2|2)     ACT="MainActivity"; APK="downloads/dirtyinit_v2.0.apk" ;;
      tools3|3) ACT="DirtyInitActivity"; APK="downloads/dirtyinit_tools3.apk" ;;
      adb|2in1) ACT="DirtyInitActivity"; APK="downloads/dirtyinit_adb5555_combined.apk" ;;
      *) die "未知部署版本: $MODE（可选 v2 / tools3 / adb）" ;;
    esac
    warn "同一次开机只能干净部署一种 payload；切换模式请先重启手机。"
    info "入口: com.dirty.init/.${ACT}  ·  对应包: ${APK}"
    adb_wrap shell am start -n "com.dirty.init/.${ACT}" --ez autorun true
    ;;

  shell)
    [ $# -ge 1 ] || die "请提供要在 init 域执行的命令"
    relay_cmd "$@"
    ;;

  status)
    info "设备序列号"
    adb_wrap get-serialno
    info "service.adb.tcp.port"
    adb_wrap shell getprop service.adb.tcp.port
    info "5555 监听状态"
    adb_wrap shell sh -c 'netstat -tln 2>/dev/null | grep 5555 || echo "<未监听>"'
    info "init relay 身份"
    relay_cmd id
    info "SELinux"
    relay_cmd getenforce
    ;;

  tune|restore)
    ACTION="restore"
    EXTRA=()
    if [ "$CMD" = "tune" ]; then
      [ $# -ge 1 ] || die "请提供调优 action（status / beast / cpu_max / thermal_stop ...）"
      ACTION="$1"; shift
      EXTRA=("$@")
    fi
    info "推送调优后端到 /data/local/tmp/dirtyinit-hw.sh"
    adb_wrap push "$ROOT/tools/dirtyinit-hw.sh" /data/local/tmp/dirtyinit-hw.sh
    info "在 init 域执行 action: ${ACTION}"
    relay_cmd sh /data/local/tmp/dirtyinit-hw.sh "$ACTION" "${EXTRA[@]}"
    ;;

  api)
    ENDPOINT="${1:-status}"; shift || true
    HOST="${INITKIT_API_HOST:-http://127.0.0.1:8080}"
    TOKEN="${INITKIT_API_TOKEN:-}"
    [ -n "$TOKEN" ] || die "请先设置环境变量 INITKIT_API_TOKEN（App Settings → API BRIDGE 获取）"
    case "$ENDPOINT" in
      ping|status|deploy) URL="${HOST}/${ENDPOINT}"; BODY="" ;;
      exec)               URL="${HOST}/exec"; BODY="${1:-\{\"cmd\":\"id\"}}" ;;
      *) die "未知 API 端点: $ENDPOINT" ;;
    esac
    if [ -n "$BODY" ]; then
      run curl -sS -X POST -H "Authorization: Bearer ${TOKEN}" -H "Content-Type: application/json" -d "$BODY" "$URL"
    else
      run curl -sS -H "Authorization: Bearer ${TOKEN}" "$URL"
    fi
    ;;

  fetch)
    run bash "$ROOT/tools/fetch-assets.sh"
    ;;

  verify)
    ( cd "$ROOT" && sha256sum -c docs/CHECKSUMS.sha256 )
    ok "全部文件校验通过"
    ;;

  list)
    say "${C_BOLD}整合的 APK / 脚本:${C_RESET}"
    ls -lh "$ROOT/downloads"
    say ""
    say "${C_BOLD}集成的子目录:${C_RESET}"
    for d in tools toolchain docs; do
      printf '  %s/%s\n' "$ROOT" "$d"
    done
    ;;

  *) die "未知命令: $CMD（用 --help 查看用法）" ;;
esac
