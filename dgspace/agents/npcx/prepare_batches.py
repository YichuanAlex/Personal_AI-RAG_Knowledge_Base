#!/usr/bin/env python3
"""批量拉取77家公司的daily_basic数据（PE, PS, PB, 市值等）
由于tushare_daily_basic需要ts_code参数，逐只查询"""
import json
import subprocess
import sys
import os

# 读取77家公司代码
with open("/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/top50_codes.json", "r") as f:
    codes = json.load(f)

print(f"共需拉取 {len(codes)} 家公司的daily_basic数据")

# 由于MCP工具需要通过外部调用，这里改用已获取的数据
# 检查已有数据：688797.SH是新股（上市首日涨幅1212%），可能没有daily_basic数据

# 需要通过tushare逐只查询，但MCP调用有限制
# 让我先把代码列表整理成便于后续批量查询的格式

# 分成4批，每批约19-20只
batch1 = codes[:19]
batch2 = codes[19:38]
batch3 = codes[38:57]
batch4 = codes[57:77]

print(f"\n批次1: {batch1}")
print(f"批次2: {batch2}")
print(f"批次3: {batch3}")
print(f"批次4: {batch4}")

# 将批次保存为JSON供后续MCP调用使用
batches = {
    "batch1": batch1,
    "batch2": batch2,
    "batch3": batch3,
    "batch4": batch4
}

with open("/Users/admin/Documents/agentrt/agentrt/dgspace/agents/npcx/top50_batches.json", "w") as f:
    json.dump(batches, f)

# 同时生成逗号分隔的字符串
for key, batch in batches.items():
    csv_str = ",".join(batch)
    print(f"\n{key} CSV格式: {csv_str}")

print("\n批次数据已保存到 top50_batches.json")
