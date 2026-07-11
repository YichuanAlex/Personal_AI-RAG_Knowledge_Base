# Gold Doc Duplicate Map

## Summary

11 gold docIds from golden/retrieval. **5 of 11** have duplicate copies (same title, different docId) in PG.

| # | canonicalTitle | goldDocId | duplicateDocIds | duplicateCount | chunkCounts | notes |
|---|---|---|---|---|---|---|
| 1 | 儿童代谢综合征临床防治指南（2025） | ui-0dfc8404 | ui-6748ad2c, ui-95ea6697 | 2 | gold=36, dup1=36, dup2=18 | |
| 2 | 糖尿病诊疗指南 | ui-11cbfe31 | - | 0 | gold=4 | single copy |
| 3 | 疟疾诊疗指南 | ui-20542e28 | ui-21a61b9a, ui-dbc8837e | 2 | gold=46, dup1=10, dup2=46 | dup2 chunk count matches gold but diff docId |
| 4 | 2024版《加速康复外科协会新生儿围手术期管理指南》解读 | ui-795e46ca | ui-1753f972, ui-d4424302 | 2 | gold=32, dup1=32, dup2=11 | |
| 5 | 《2022年美国肝病学会临床实践指南：原发性硬化性胆管炎和胆管癌的管理》摘译.pdf | ui-7cd73c8b | - | 0 | gold=20 | single copy |
| 6 | 标准化糖尿病足等级中心建设专家指导意见（2025版） | ui-9422d511 | ui-2c2fb0b5, ui-f3cd50f0 | 2 | gold=42, dup1=16, dup2=42 | |
| 7 | 胆管炎摘译-v3 | ui-a20c7a26 | - | 0 | gold=27 | single copy |
| 8 | 急性心肌梗死诊疗指南 | ui-af3456bb | - | 0 | gold=4 | single copy |
| 9 | 人工肝血液净化系统治疗指南（2023年版） | ui-e9b9d512 | ui-1a3ffc66, ui-64b1b887 | 2 | gold=49, dup1=13, dup2=49 | |
| 10 | 糖尿病"三师共管"诊疗模式应用指南（2024版） | ui-eb946bad | - | 0 | gold=45 | single copy |
| 11 | 肥厚型心肌病指南测试 | ui-ff3dc207 | - | 0 | gold=53 | single copy |

## Duplicate details

### 1. 儿童代谢综合征临床防治指南（2025）
- gold: `ui-0dfc8404` (36 chunks)
- `ui-6748ad2c` (36 chunks) — same chunk count
- `ui-95ea6697` (18 chunks) — half chunks

### 2. 疟疾诊疗指南
- gold: `ui-20542e28` (46 chunks)
- `ui-21a61b9a` (10 chunks) — smaller
- `ui-dbc8837e` (46 chunks) — same chunk count

### 3. 2024版《加速康复外科协会新生儿围手术期管理指南》解读
- gold: `ui-795e46ca` (32 chunks)
- `ui-1753f972` (32 chunks) — same chunk count
- `ui-d4424302` (11 chunks) — smaller

### 4. 标准化糖尿病足等级中心建设专家指导意见（2025版）
- gold: `ui-9422d511` (42 chunks)
- `ui-2c2fb0b5` (16 chunks) — smaller
- `ui-f3cd50f0` (42 chunks) — same chunk count

### 5. 人工肝血液净化系统治疗指南（2023年版）
- gold: `ui-e9b9d512` (49 chunks)
- `ui-1a3ffc66` (13 chunks) — smaller
- `ui-64b1b887` (49 chunks) — same chunk count

## Caveat

- `ui-a20c7a26` (胆管炎摘译-v3) and `ui-7cd73c8b` (PSC 摘译) are distinct titles, no overlap.
- 6 gold docs are unique docId per title — no duplicates.