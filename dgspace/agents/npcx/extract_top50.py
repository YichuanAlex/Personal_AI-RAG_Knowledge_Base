#!/usr/bin/env python3
"""提取最近一周每天成交额前50的公司，汇总去重，输出股票代码列表"""
import json
import os

DATA_DIR = "/Users/admin/Documents/agentrt/.run/data/tool-output"

# 6个交易日的日线数据文件
files = {
    "20260616": "tool_efa4e2a090011QyivpZrq",
    "20260617": "tool_efa4e2d09001t5DqNs3en",
    "20260618": "tool_efa4e3029001z1GMmvQ5y",
    "20260622": "tool_efa4e3327001XH1vE47GB",
    "20260623": "tool_efa4e36210014lDhuVjQR",
    "20260624": "tool_efa4e3923001o8QIUtCIC",
}

all_top50 = {}  # date -> list of top50 codes
all_codes_set = set()

for date, fname in files.items():
    fpath = os.path.join(DATA_DIR, fname)
    with open(fpath, "r") as f:
        content = f.read()
    
    # Parse JSON - the data is a JSON array
    # Find the JSON array in the content
    # The content might have multiple lines or be one big line
    try:
        data = json.loads(content)
    except json.JSONDecodeError:
        # Try to find the array
        start = content.find("[")
        end = content.rfind("]") + 1
        data = json.loads(content[start:end])
    
    # Filter: only SH and SZ stocks (exclude BJ)
    filtered = [d for d in data if d["ts_code"].endswith(".SH") or d["ts_code"].endswith(".SZ")]
    
    # Sort by amount descending
    filtered.sort(key=lambda x: x["amount"], reverse=True)
    
    # Take top 50
    top50 = filtered[:50]
    top50_codes = [d["ts_code"] for d in top50]
    all_top50[date] = top50_codes
    all_codes_set.update(top50_codes)
    
    print(f"\n=== {date} 成交额TOP50 ===")
    for i, d in enumerate(top50):
        amount_yi = d["amount"] / 100000  # 千元 -> 亿元
        print(f"  {i+1}. {d['ts_code']} 成交额={amount_yi:.1f}亿 收盘={d['close']} 涨跌={d['pct_chg']:.2f}%")

print(f"\n=== 汇总：所有日期TOP50去重后的股票总数: {len(all_codes_set)} ===")
print(f"股票代码列表:")
codes_list = sorted(list(all_codes_set))
for c in codes_list:
    print(f"  {c}")

# Save the code list for next step
with open("/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/top50_codes.json", "w") as f:
    json.dump(codes_list, f)

# Also save daily top50 details
detail_data = {}
for date, fname in files.items():
    fpath = os.path.join(DATA_DIR, fname)
    with open(fpath, "r") as f:
        content = f.read()
    try:
        data = json.loads(content)
    except json.JSONDecodeError:
        start = content.find("[")
        end = content.rfind("]") + 1
        data = json.loads(content[start:end])
    
    filtered = [d for d in data if d["ts_code"].endswith(".SH") or d["ts_code"].endswith(".SZ")]
    filtered.sort(key=lambda x: x["amount"], reverse=True)
    top50 = filtered[:50]
    detail_data[date] = top50

with open("/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/top50_daily_detail.json", "w") as f:
    json.dump(detail_data, f)

print("\n数据已保存到 top50_codes.json 和 top50_daily_detail.json")
