#!/usr/bin/env bash
# ==============================================================================
# InitKit · 校验发行物 SHA-256
# ==============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
printf '\n  校验 SHA-256...\n'
( cd "$ROOT" && sha256sum -c docs/CHECKSUMS.sha256 )
printf '  ✓ 全部通过\n'
