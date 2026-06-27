---
name: tfs-email-notification
description: Use when 发送升级包邮件、自定义HTML邮件、或企业微信推送通知 — 任何需要通知相关人员的需求场景
keywords: [邮件, 通知, 升级包邮件, 企业微信, 邮件发送, email, notification, wecom, 推送]
requires_tools: [mcp__tfs2018]
---

# TFS 需求邮件通知

## 概述

本技能聚合了原 `tfs-email-sending`、`tfs-wecom-push` 等约 5 个碎片技能，统一为"邮件通知"一个入口。支持升级包邮件、自定义HTML邮件和企业微信推送。

## 执行方式

```
/tfs-email-notification <子流程> <参数>
```

**子流程**：
- `升级包 <需求ID> <升级包路径>` — 发送升级包邮件
- `邮件` — 发送自定义HTML邮件
- `推送 <消息内容>` — 企业微信推送

示例：
- `/tfs-email-notification 升级包 1569856 D:\release\需求#1569856_升级包.zip`
- `/tfs-email-notification 推送 需求1569856已超期`

---

## 子流程详解

### 1. 升级包邮件发送

**操作步骤**：
1. 从TFS获取需求详情：`tfs_get_workitem(id=<需求ID>)`
2. 提取关键信息：
   - 需求标题
   - 产品/模块名称
   - 客户名称（`Winning.Custom.Name`）
   - 开发负责人（`Winning.Dev.Leader`）
   - 实施邮箱（`Pmis.User`）
   - 实施名（`Pmis.User.Name`）
3. 确定收件人和抄送人
4. 生成邮件内容（HTML格式）
5. 发送邮件（含升级包附件）

**收件人/抄送规则**：

```
收件人：
  优先级1：Pmis.User（实施邮箱），如 z_kh@winning.com.cn
  优先级2：默认实施收件人（配置中的 default_recipients.implementation）

抄送人：
  必须：Winning.Dev.Leader（开发负责人），如 liu_j@winning.com.cn
  可选：默认项目经理（配置中的 default_recipients.project_manager）
  TFS身份格式转换：liu_j(刘剑) <WINNING\liu_j> → liu_j@winning.com.cn

确认流程：
  发送前必须询问用户是否需要增加额外抄送人
  用户说"不需要/没有" → 直接发送
  用户说"需要/有" → 等待用户提供额外抄送邮箱后发送
```

**邮件内容模板**：

```
邮件主题：【升级包】{需求标题} - {客户名称}({项目名称})

邮件正文包含以下章节：
1. 升级说明（项目、需求ID、时间、开发者）
2. 升级内容概述（需求描述摘要）
3. 附件说明（升级包文件名和大小）
4. 部署注意事项
5. 技术支持联系方式
```

**邮件发送执行**：
- AI 直接生成 HTML 邮件内容
- 通过智能体内置的邮件发送能力或 MCP 工具发送
- SMTP 配置由智能体环境提供，无需外部配置文件

### 2. 自定义HTML邮件

**参数**：
- `to_addresses`：收件人邮箱（字符串或列表）
- `subject`：邮件主题
- `content`：邮件内容（HTML格式）
- `cc_addresses`：抄送邮箱（可选）
- `attachment_path`：附件路径（可选）

**操作**：AI 直接生成邮件内容并发送

### 3. 企业微信推送

**触发场景**：
- 需求超期预警推送
- 需求完成通知
- 用户主动调用

**推送内容格式**：

```
### 需求超期预警
- 需求ID：{ID}
- 标题：{标题}
- 指派给：{指派人}
- 期望日期：{日期}
- 超期天数：{天数}
- 优先级：{级别}

### 需求完成通知
- 需求ID：{ID}
- 标题：{标题}
- 完成日期：{日期}
- 升级包：{路径}
```

**推送执行**：通过企业微信 webhook URL 发送消息

---

## 邮件配置参考

SMTP 配置由智能体环境管理，AI 无需维护配置文件。参考配置项：

```
配置项                  说明                    示例值
───────────────────────  ──────────────────────  ────────────────────────
smtp_host                SMTP服务器              smtphz.qiye.163.com
smtp_port                SMTP端口(SSL)           994
from_email               发件人邮箱              your_name@winning.com.cn
password                 邮箱授权码              从邮箱设置获取
signature                邮件签名(可选)          此邮件为AI助手自动发送
```

**授权码获取步骤**：
1. 登录 webmail.winning.com.cn
2. 设置 → POP3/SMTP/IMAP → 客户端授权 → 新增授权码
3. 生成授权码

---

## MCP 工具调用

| MCP 工具 | 用途 |
|---------|------|
| `tfs_get_workitem` | 获取需求详情（提取收件人/抄送人） |
| `tfs_list_attachments` | 列出需求附件（升级包） |
| `tfs_download_attachments` | 下载需求附件 |
| `tfs_add_comment` | 添加发送记录注释 |

---

## 注意事项

1. 发送前必须询问用户是否需要额外抄送人
2. TFS 身份格式（`WINNING\账号`）必须转换为企业邮箱格式（`账号@winning.com.cn`）
3. 开发负责人必须加入抄送（不为空时）
4. 升级包附件建议控制在 50MB 以内
5. 邮件内容使用 HTML 格式，支持表格和样式
6. 企业微信推送使用 webhook，需配置 WECOM_WEBHOOK_URL
7. 邮件发送失败时检查网络、授权码、防火墙端口
