#!/bin/bash
# =============================================================
# RAG 评估一键脚本
# 用法:
#   ./agt2java/scripts/run-rag-eval.sh           # 全部 eval 测试
#   ./agt2java/scripts/run-rag-eval.sh baseline  # 仅基线
#   ./agt2java/scripts/run-rag-eval.sh extended  # 仅扩展
#   ./agt2java/scripts/run-rag-eval.sh all       # 全部单元 + eval
# =============================================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
RAG_DIR="$(cd "$SCRIPT_DIR/../../agentrt-rag" && pwd)"

cd "$RAG_DIR"

echo "==============================="
echo " RAG Evaluation Runner"
echo " Target: $RAG_DIR"
echo "==============================="

case "${1:-eval}" in
  baseline)
    echo ""
    echo ">>> Running: Baseline Eval (single doc, 5 queries)"
    echo ""
    mvn -Dtest=RagEvalBaselineTest -Dtags=eval test
    ;;
  extended)
    echo ""
    echo ">>> Running: Extended Eval (4 docs, 22 queries, 3 modes)"
    echo ""
    mvn -Dtest=RagEvalExtendedTest -Dtags=eval test
    ;;
  eval)
    echo ""
    echo ">>> Running: ALL Eval tests (@Tag eval)"
    echo ""
    mvn -Dtags=eval test
    ;;
  all)
    echo ""
    echo ">>> Running: Unit tests first..."
    echo ""
    mvn test -Dtags='!eval' || echo "(some unit tests may need PG — continuing)"

    echo ""
    echo ">>> Running: ALL Eval tests (@Tag eval)"
    echo ""
    mvn -Dtags=eval test
    ;;
  *)
    echo "Usage: $0 {baseline|extended|eval|all}"
    exit 1
    ;;
esac

echo ""
echo "==============================="
echo " Done."
echo "==============================="
