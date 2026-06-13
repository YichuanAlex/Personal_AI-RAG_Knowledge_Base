#!/usr/bin/env bash
# 运行科室查询集成测试，结果写入 target/rest-dept-query-result.json
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR/.."
echo "==> 运行 RestDeptQueryViaCatalogIT（需 172.16.7.105:80 可达）"
mvn test -Dtest=RestDeptQueryViaCatalogIT
OUT="$PWD/target/rest-dept-query-result.json"
if [[ -f "$OUT" ]]; then
  echo ""
  echo "==> 科室数据已写入:"
  echo "    $OUT"
  echo ""
  echo "==> 前 5 条科室:"
  python3 - <<PY
import json
with open("$OUT") as f:
    j = json.load(f)
data = j.get("data")
if isinstance(data, list):
    rows = data
elif isinstance(data, dict):
    rows = data.get("data") or data.get("records") or []
else:
    rows = []
print(f"共 {len(rows)} 条")
for i, r in enumerate(rows[:5]):
    print(f"  {i+1}. {r.get('orgName')} ({r.get('orgNo')})")
PY
else
  echo "未生成 $OUT，请检查测试是否跳过或失败" >&2
  exit 1
fi
