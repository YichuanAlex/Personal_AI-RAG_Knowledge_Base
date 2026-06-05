#!/usr/bin/env bash
# system/tools CLI 冒烟测试 — 仅覆盖本目录工具（不含 agents/doppel）
set -uo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
PASS=0
FAIL=0
SKIP=0
WARN=0

green() { printf '\033[32m%s\033[0m\n' "$*"; }
red()   { printf '\033[31m%s\033[0m\n' "$*"; }
yellow(){ printf '\033[33m%s\033[0m\n' "$*"; }

run_node() {
  local name="$1" args="$2"
  local script="$ROOT/$name/scripts/run.js"
  if [[ ! -f "$script" ]]; then
    red "  ✗ $name — script missing"
    ((FAIL++)) || true
    return
  fi
  local out
  if out=$(echo "$args" | node "$script" 2>&1); then
    if echo "$out" | grep -q '"success":true'; then
      green "  ✓ $name"
      ((PASS++)) || true
    else
      red "  ✗ $name — no success envelope: $out"
      ((FAIL++)) || true
    fi
  else
    red "  ✗ $name — exit $? : $out"
    ((FAIL++)) || true
  fi
}

run_cli_pkg() {
  local pkg="$1" entry="$2" tool="$3" args="$4" expect="${5:-success}"
  local dir="$ROOT/$pkg"
  local out rc=0
  out=$(cd "$dir" && $entry run "$tool" --json "$args" --json-output 2>&1) || rc=$?
  if [[ "$expect" == "success" ]]; then
    if [[ $rc -eq 0 ]] && echo "$out" | grep -qE '"success"[[:space:]]*:[[:space:]]*true'; then
      green "  ✓ $pkg/$tool"
      ((PASS++)) || true
    else
      red "  ✗ $pkg/$tool — rc=$rc"
      echo "    $(echo "$out" | head -c 200)"
      ((FAIL++)) || true
    fi
  else
    if [[ $rc -ne 0 ]] && echo "$out" | grep -qE '"success"[[:space:]]*:[[:space:]]*false'; then
      yellow "  ⚠ $pkg/$tool — 预期需配置/网络，CLI 链路正常"
      ((WARN++)) || true
    elif echo "$out" | grep -qE '错误:|ValueError|未找到|配置|缺少|password|请提供|账号'; then
      yellow "  ⚠ $pkg/$tool — 预期需配置/网络，CLI 链路正常"
      ((WARN++)) || true
    elif [[ $rc -eq 0 ]] && echo "$out" | grep -q '"success":true'; then
      green "  ✓ $pkg/$tool — 意外成功"
      ((PASS++)) || true
    else
      red "  ✗ $pkg/$tool — 异常失败 rc=$rc"
      echo "    $(echo "$out" | head -c 200)"
      ((FAIL++)) || true
    fi
  fi
}

check_entry() {
  local entry="$1"
  if ! command -v "$entry" &>/dev/null; then
    red "  ✗ $entry 未安装（请在对应目录 pip install -e .）"
    ((FAIL++)) || true
    return 1
  fi
  return 0
}

echo "=== dspace/system/tools CLI 冒烟测试 ==="
echo "目录: $ROOT"
echo

echo "[1] Node 脚本工具 (system_ping / system_echo / system_calc)"
run_node system_ping '{}'
run_node system_echo '{"message":"smoke test"}'
run_node system_calc '{"a":6,"b":3,"op":"*"}'
echo

echo "[2] system-mail-cli"
if check_entry system-mail-cli; then
  system-mail-cli list --json >/dev/null 2>&1 && green "  ✓ system-mail-cli list" || red "  ✗ system-mail-cli list"
  run_cli_pkg system_mail system-mail-cli read_email '{"limit":1}'
  run_cli_pkg system_mail system-mail-cli send_email '{"to":"303240304@qq.com","subject":"[smoke] agentrt","body":"cli smoke test"}'
fi
echo

echo "[3] system-tfs-cli"
if check_entry system-tfs-cli; then
  system-tfs-cli list --json >/dev/null 2>&1 && green "  ✓ system-tfs-cli list" || red "  ✗ system-tfs-cli list"
  # 无需 TFS 连接
  run_cli_pkg system_tfs system-tfs-cli tfs_get_collections '{}'
  run_cli_pkg system_tfs system-tfs-cli tfs_set_collection '{"collection":"WINNING-6.0"}'
  # 需 tfs.yaml + 网络 — 验证 CLI 能调通、错误信息合理即可
  for tool in \
    tfs_get_work_item \
    tfs_fetch_query_results \
    tfs_list_repositories \
    tfs_get_work_item_relations \
    tfs_create_work_item \
    tfs_add_work_item_comment \
    tfs_add_work_item_tags \
    tfs_update_work_item_state \
    tfs_update_demand_analysis \
    tfs_upload_work_item_attachment \
    tfs_download_attachments \
    tfs_find_similar_closed_work_items; do
    run_cli_pkg system_tfs system-tfs-cli "$tool" '{}' config
  done
fi
echo

echo "=== 汇总 ==="
echo "通过: $PASS | 配置/网络预期: $WARN | 失败: $FAIL"
if [[ $FAIL -gt 0 ]]; then
  exit 1
fi
exit 0
