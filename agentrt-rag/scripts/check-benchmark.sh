#!/bin/bash
# OmniDocBench 分层采样 benchmark 监控
# Usage: ./scripts/check-benchmark.sh

LOG=/tmp/benchmark-run.log
PID=$(pgrep -f "OmniDocBenchParserBenchmarkTest" 2>/dev/null | head -1)
REPORT_DIR=target/parse-golden-report/paddleocr-vl

# Section: status
echo "============================================"
echo "  OmniDocBench Stratified 监控"
echo "============================================"
if [ -n "$PID" ]; then
    echo "  Status:   RUNNING (PID $PID)"
    echo "  Elapsed:  $(ps -o etime= -p $PID 2>/dev/null | xargs)"
else
    echo "  Status:   STOPPED"
fi
echo ""

# Section: progress
echo "--- Progress ---"
if [ -d "$REPORT_DIR" ]; then
    DONE_COUNT=$(ls "$REPORT_DIR"/*.json 2>/dev/null | grep -v summary | grep -v _debug | wc -l)
    echo "  Completed: $DONE_COUNT / 45"
    echo "  Files:"
    ls "$REPORT_DIR"/*.json 2>/dev/null | grep -v summary | grep -v _debug | while read f; do
        basename "$f" .json
    done
else
    echo "  No results yet"
fi
echo ""

# Section: last log lines
echo "--- Recent Log ---"
if [ -f "$LOG" ]; then
    tail -15 "$LOG"
fi
echo ""

# Section: category breakdown
echo "--- Category Distribution ---"
if [ -f "$REPORT_DIR/summary.json" ]; then
    python3 -c "
import json
with open('$REPORT_DIR/summary.json') as f:
    s = json.load(f)
print(f'  Total docs: {s[\"totalDocs\"]}')
print(f'  Overall: {s[\"overallGate\"]}')
for k,v in s['summary'].items():
    print(f'  {k}: {v:.4f}')
print(f'  Failing: {len(s[\"failingDocs\"])} docs')
" 2>/dev/null
fi
echo ""
echo "--- Debug artifacts ---"
DEBUG_DIR="$REPORT_DIR/_debug"
if [ -d "$DEBUG_DIR" ]; then
    echo "  Debug dir: $DEBUG_DIR"
    ls "$DEBUG_DIR"/*.json 2>/dev/null | wc -l | xargs echo "  Files:"
fi
echo "============================================"
