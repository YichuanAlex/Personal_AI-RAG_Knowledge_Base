#!/usr/bin/env python3
"""从已获取的daily_basic数据中提取77家公司的最新数据"""

# 已成功获取的数据（通过逐只ts_code查询）
# 需要整理77家公司在20260624的数据

# 已获取的数据来源：
# - 000021.SZ: 单只查询成功
# - 300308.SZ: 历史范围查询成功（取20260624那条）
# - 603986.SH: 历史范围查询成功（取20260624那条）

# 由于逗号分隔查询返回空数据，需要逐只查询
# 但MCP调用有次数限制，让我先整理已获取的数据

import json

# 已确认获取到的数据（20260624交易日）
daily_basic_data = {}

# 000021.SZ 深科技
daily_basic_data["000021.SZ"] = {
    "close": 50.27, "pe": 69.6883, "pe_ttm": 66.0119, "pb": 5.9238, 
    "ps": 5.0258, "ps_ttm": 4.9138, "total_mv": 7914356.9846, "circ_mv": 7913197.2557
}

# 300308.SZ 中际旭创
daily_basic_data["300308.SZ"] = {
    "close": 1312.18, "pe": 135.5334, "pe_ttm": 97.8929, "pb": 41.1213,
    "ps": 38.2686, "ps_ttm": 28.659, "total_mv": 146338866.8646, "circ_mv": 145644080.6764
}

# 603986.SH 科大讯飞
daily_basic_data["603986.SH"] = {
    "close": 705.09, "pe": 300.2365, "pe_ttm": 172.1247, "pb": 19.5778,
    "ps": 53.762, "ps_ttm": 43.0915, "total_mv": 49479662.5464
}

# 688008.SH 澜起科技（从之前分析已知）
daily_basic_data["688008.SH"] = {
    "close": 266.49, "pe_ttm": 127.35, "pb": 15.62,
    "ps_ttm": 57.19, "total_mv": 32570000  # 约3257亿
}

print(f"已确认获取到 {len(daily_basic_data)} 家公司的daily_basic数据")
print("还需要逐只获取剩余74家公司的数据")

# 保存已获取数据
with open("/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/daily_basic_partial.json", "w") as f:
    json.dump(daily_basic_data, f, indent=2)

# 列出还需要获取的公司
all_codes = json.load(open("/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/top50_codes.json"))
remaining = [c for c in all_codes if c not in daily_basic_data]
print(f"\n剩余需获取的公司数量: {len(remaining)}")
print("剩余公司代码列表:")
for c in remaining:
    print(f"  {c}")

# 保存剩余列表
with open("/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/remaining_codes.json", "w") as f:
    json.dump(remaining, f)
