---
name: tfs-toolkit
description: Use when 查询TFS字段、同步分支、搜索工作项、查迭代映射、统计代码改动、TFVC文件操作、或查交易日历 — 任何TFS辅助查询和工具操作场景
keywords: [工具, 分支同步, 数据下载, 字段查询, TFVC, 代码统计, 搜索, 迭代映射, 交易日历, toolkit, utility]
requires_tools: [mcp__tfs2018]
---

# TFS 通用工具集

## 概述

本技能聚合了原 `tfs-branch-sync`、`tfs-data-download`、`tfs-field-query`、`tfs-tfvc-upload`、`tfs-code-stats` 等约 15 个碎片技能，统一为"通用工具集"一个入口。提供各类辅助操作，其他技能需要时也可调用。

## 执行方式

```
/tfs-toolkit <子流程> <参数>
```

**子流程**：
- `字段 <需求ID>` — 查询需求/工作项的全部字段
- `分支 <需求ID>` — 同步/查询分支信息
- `搜索 <关键词>` — 搜索工作项
- `迭代 <迭代名>` — 查询迭代映射
- `统计 <需求ID>` — 代码改动统计
- `日历 [日期]` — 查询交易日历
- `上传 <文件路径> <需求ID>` — TFVC文件上传
- `下载 <需求ID>` — 下载数据/附件

示例：
- `/tfs-toolkit 字段 1569856`
- `/tfs-toolkit 搜索 自助机`
- `/tfs-toolkit 迭代 6.0.2502.25.his`
- `/tfs-toolkit 日历`

---

## 子流程详解

### 1. 字段查询

**用途**：获取工作项的全部字段列表和值，用于调试、确认字段名、查看完整信息

**操作**：
```
调用 MCP：tfs_get_workitem(id=<需求ID>)
```

**输出格式**：
```
中文标签           referenceName                    当前值
───────────────  ───────────────────────────────  ──────────
标题              System.Title                     xxx
状态              System.State                     已建议
指派给            System.AssignedTo                WINNING\xxx
...（全部字段）
```

**用途场景**：
- 确认 TFS 实例实际存在哪些字段
- 诊断 WIQL 字段名错误
- 查看需求完整信息辅助决策

### 2. 分支同步/查询

**用途**：查询需求关联的Git分支、基线分支、feature分支信息

**操作**：
```
获取Git仓库列表：tfs_get_git_repositories(project=<项目>)
获取分支信息：tfs_get_branch(repository=<仓库>)
创建分支：git CLI（git push origin <基线分支>:refs/heads/<新分支名>）
```

**基线分支解析规则**：
```
迭代名 → 基线分支映射（示例）：
6.0.2502.25.his → branch-from/V6.0-20250225-it
6.0.2412.15.his → branch-from/V6.0-20241215-it（+客户override）
```

**客户Override分支**：
- 丽水、重儿、泰康等有独立客户基线分支
- 从需求 `Winning.Custom.Name` 字段解析客户名称
- 匹配 `_customerOverrides` 中的 override 分支

### 3. 搜索工作项

**用途**：按关键词搜索工作项，用于定位需求、Bug、任务

**操作**：
```
简单搜索：tfs_search_work_items(query=<关键词>)
WIQL搜索：tfs_query_wiql(project=<项目>, query=<WIQL语句>)
```

**常用WIQL查询模板**：

```
-- 搜索关键词
WHERE [System.Title] CONTAINS '<关键词>'
  OR [System.Description] CONTAINS '<关键词>'

-- 按状态筛选
WHERE [System.State] IN ('已建议', '活动', '已分析')

-- 按指派人筛选
WHERE [System.AssignedTo] IN ('WINNING\\xxx')

-- 按产品筛选
WHERE [Winning.Product.Name] CONTAINS '<产品名>'

-- 组合查询
WHERE [System.WorkItemType] = '需求'
  AND [System.State] = '活动'
  AND [System.AssignedTo] IN ('WINNING\\xxx', 'WINNING\\yyy')
```

### 4. 迭代映射查询

**用途**：查询迭代版本与基线分支的映射关系

**映射规则**（参考 iteration-map.json 结构）：

```
迭代                基线分支                              客户Override
──────────────────  ───────────────────────────────────  ──────────────────
6.0.2502.25.his    branch-from/V6.0-20250225-it         (默认，无Override)
6.0.2412.15.his    branch-from/V6.0-20241215-it         丽水/重儿/泰康...
6.0.2403.15.his    branch-from/V6.0-20240315-it         TAIKANG/TAIKANG2.0
```

**查询操作**：
1. 从需求获取迭代路径：`System.IterationPath`
2. 解析迭代名（如 `6.0.2502.25.his`）
3. 查找对应的基线分支
4. 检查客户Override是否生效

### 5. 代码统计

**用途**：统计需求的代码改动量

**操作**：
```
获取提交历史：tfs_get_commits(repository=<仓库>, branch=<分支>)
```

**统计维度**：
- 改动文件数
- 新增行数 / 删除行数
- 涉及仓库数
- 涉及模块分布

**输出格式**：
```
仓库            改动文件  新增行  删除行  模块
──────────────  ────────  ──────  ──────  ──────
his-public      15        320     80      公共
his-register    8         150     30      登记
...
```

### 6. 交易日历查询

**用途**：查询TFS项目的工作日历，判断某日期是否为工作日

**操作**：
```
WIQL查询交易日历：
WHERE [System.TeamProject] = '<项目>'
  AND is_open = '1'
```

**用途场景**：
- 超期预警计算（跳过非工作日）
- 交付日期预估
- 统计周期划分

### 7. TFVC 文件上传

**用途**：上传附件到TFS工作项，或获取/下载TFVC中的文件

**操作**：
```
上传附件到工作项：tfs_upload_attachment(id=<工作项ID>, path=<本地文件路径>)
列出TFVC目录：tfs_list_tfvc_items(project=<项目>, path=<TFVC路径>)
获取TFVC文件：tfs_get_tfvc_file(project=<项目>, path=<TFVC文件路径>)
下载TFVC文件：tfs_download_tfvc_files(project=<项目>, paths=<路径列表>)
```

**注意事项**：
- TFVC路径格式：`$/项目名/文件夹/文件名`
- 上传前确认路径存在
- 大文件可能需要分块上传

### 8. 数据下载

**用途**：下载TFS工作项的附件或数据

**操作**：
```
获取需求关联的附件：tfs_get_workitem(id=<需求ID>)
从返回结果中提取附件URL
```

**下载场景**：
- 下载需求分析文档附件
- 下载升级包附件
- 下载评审报告

---

## MCP 工具调用

| MCP 工具 | 用途 |
|---------|------|
| `tfs_get_workitem` | 获取工作项详情和全部字段 |
| `tfs_get_work_items` | 批量获取 |
| `tfs_search_work_items` | 搜索工作项 |
| `tfs_query_wiql` | WIQL查询 |
| `tfs_list_repos` | 获取Git仓库列表 |
| `tfs_list_branches` | 列出仓库分支 |
| `tfs_get_branch` | 获取分支详情 |
| `tfs_get_commits` | 获取提交历史 |
| `tfs_create_pr` | 创建PR |
| `tfs_get_relations` | 获取关联关系 |
| `tfs_get_projects` | 获取项目列表 |
| `tfs_list_collections` | 列出TFS集合 |
| `tfs_set_collection` | 设置当前集合 |
| `tfs_get_current_collection` | 获取当前集合 |
| `tfs_list_tfvc_branches` | 列出TFVC分支 |
| `tfs_list_tfvc_items` | 列出TFVC目录 |
| `tfs_get_tfvc_file` | 获取TFVC文件 |
| `tfs_download_tfvc_files` | 下载TFVC文件 |
| `tfs_get_tfvc_changeset` | 获取TFVC变更集 |
| `tfs_get_tfvc_changeset_changes` | 获取变更集改动 |
| `tfs_list_tfvc_changesets` | 列出TFVC变更集 |
| `tfs_upload_attachment` | 上传附件到工作项 |
| `tfs_download_attachments` | 下载工作项附件 |
| `tfs_list_attachments` | 列出工作项附件 |
| `tfs_run_saved_query` | 执行保存的查询 |
| `tfs_custom_query` | 自定义查询 |
| `tfs_whoami` | 当前用户信息 |
| `tfs_update_token` | 更新认证Token |

---

## 注意事项

1. 字段查询是调试和确认字段名的最可靠方式，WIQL报错时优先用此工具确认实际字段名
2. 迭代映射需考虑客户Override，不同客户可能走不同基线分支
3. WIQL查询跨项目时不要用 `[System.TeamProject] = @Project`
4. TFS 2018 认证必须使用域账号 + PAT，不接受空用户名
5. 代码统计基于commit历史，未提交的改动不计入
6. TFVC上传路径必须符合TFS项目结构
7. 分支操作前确认基线分支在origin上存在
