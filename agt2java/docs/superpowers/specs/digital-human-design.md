---
title: 数字人/数字分身产品设计方案
version: 2.0
date: 2026-05-18
status: draft
---

# 数字人/数字分身产品设计方案

## 1. 产品定位

基于AgentRT平台构建数字人产品，包含两种产品形态：

- **智能体（AGENT）**：专业能力型，以知识和能力为核心，面向医院场景的专业角色（医生、护士、分诊等）
- **数字分身（CLONE）**：个人分身型，克隆用户的知识、风格、记忆，代替用户处理重复性任务

| 维度 | 决策 |
|------|------|
| 目标用户 | B端医院优先，后续扩展C端个人用户 |
| 交互方式 | 渐进式多模态（文字→语音→视觉形象） |
| 人设深度 | 智能体浅层（角色+知识库），分身深层（角色+知识+记忆+风格+情感） |
| 商业推进 | 同时推进两者，底层架构统一 |
| 部署方式 | 服务器集群部署（医院内网），分身数据隐私隔离 |

## 2. 架构方案：Agent扩展模式

在AgentRT现有Agent系统上扩展，引入Persona概念作为Agent的超集。

核心原因：
- 最小化改动，复用已有Agent注册/策略/工具/会话体系
- 智能体和分身共用底层，在人设深度上分化
- 存储架构清晰：智能体纯数据库，分身数据库+对象存储，技能Git仓库

### 2.1 两种Persona的本质区别

```
智能体：
  ┌──────────────────────┐
  │  一个角色定义（数据）   │  ← 全部在数据库
  │  没有工作空间概念      │  ← 不需要文件目录
  │  没有个人数据          │  ← 公共角色，所有人共用
  └──────────────────────┘

数字分身：
  ┌──────────────────────┐
  │  角色+个人化数据       │  ← 数据库（结构化）
  │  +                    │
  │  个人原始资料空间       │  ← 对象存储（邮件/笔记/文档）
  └──────────────────────┘
```

### 2.2 存储架构（渐进式）

**Phase 1（智能体阶段）—— 三层存储即可：**

```
┌─────────────────────────────────────────┐
│  ① PostgreSQL — 结构化数据               │
│     persona定义、能力档案、会话、审计      │
│                                          │
│  ② PostgreSQL (pgvector) — 向量索引      │
│     知识向量、检索用                       │
│                                          │
│  ③ Git仓库 — 技能包+知识文档+静态资源      │
│     完整目录结构、可执行代码、版本管理      │
│     部署时clone到共享文件系统(NFS)         │
│                                          │
│  ④ Redis — 烨数据/缓存                    │
│     会话状态、emotionalState              │
└─────────────────────────────────────────┘
```

**Phase 2（加入分身后）—— 增加MinIO：**

```
┌─────────────────────────────────────────┐
│  ① PostgreSQL — 结构化数据               │
│     + 分身记忆、风格模型、能力档案         │
│                                          │
│  ② PostgreSQL (pgvector) — 向量索引      │
│     + 记忆向量                            │
│                                          │
│  ③ Git仓库 — 技能包+知识文档+静态资源      │
│                                          │
│  ⑤ MinIO — 分身私有数据+动态产物          │
│     学习源数据(邮件/笔记)、生成的PPT/报告   │
│     （MinIO仅分身阶段才需要）               │
│                                          │
│  ④ Redis — 烨数据/缓存                    │
└─────────────────────────────────────────┘
```

### 2.3 数据分类存储规则

| 数据类型 | 特征 | Phase 1存储 | Phase 2存储 | 原因 |
|---------|------|------------|------------|------|
| 人设卡字段 | 几十到几百字 | PG | PG | 结构化，关联查询 |
| 能力/技能绑定 | 短文本+关系 | PG | PG | 多对多关系 |
| 技能包(SKILL.md+references+scripts) | 多文件有目录结构 | Git+NFS | Git+NFS | 需保持目录结构、相对路径引用、可执行代码 |
| 技能元数据(名称/版本/绑定) | 短文本 | PG | PG | 方便查询和管理 |
| 知识原始文档 | 人工编审的医学资料 | Git | Git | 适合版本管理，低频更新 |
| 知识向量 | 高维浮点数组 | pgvector | pgvector | 向量检索 |
| 长期记忆条目 | 短文本+时间戳 | PG | PG | 按时间/关键词检索 |
| 风格模型 | JSON几十KB | — | PG | 系统自动生成，动态更新 |
| 分身学习源文件 | 用户邮件/笔记等 | — | MinIO | 高频变化，个人隐私，不适合Git |
| 动态产物(PPT/报告) | 每次会诊生成 | — | MinIO | 运行时产物，不适合版本管理 |
| 头像/静态资源 | 图片，设了不变 | Git | Git | 静态资产 |
| 会话状态 | 烨数据 | Redis | Redis | 频繁读写 |

### 2.4 技能包为什么必须放Git

实际的技能是多文件、有层级、有交叉引用的软件包：

```
mdt-admission/
  ├── SKILL.md               ← 119行，含7步流程定义
  ├── references/
  │   ├── ruleset/mapping/   ← YAML规则文件（icd_mapping、disease_configs等）
  │   ├── schema/            ← JSON schema
  │   └── reference.md       ← 错误码定义
  │   └── scripts/           ← Python脚本

mdt-scheduling/
  ├── SKILL.md               ← 276行，含8步流程+分支图
  ├── references/            ← 按需加载的5个参考文件
  ├── scripts/               ← ontology_query.py等可执行代码
  ├── config/                ← 配置文件
  ├── data/                  ← 数据文件
```

技能不适合MinIO的原因：
- MinIO存独立blob，丢失目录结构和相对路径（如 `[mdt_status_terminology.md§3.2]`）
- 技能内有可执行代码（scripts/），需要作为文件直接运行
- AgentRT用WatchService做热加载，MinIO没有文件级变更通知

技能适合Git的原因：
- 保持完整目录结构和相对路径引用
- 版本管理（tag/branch）
- 集团分发：中心仓库PR审核 → 各院区git pull
- 部署时clone到NFS共享文件系统 → 所有集群节点共用

技能生命周期：

```
1. 开发者在Git仓库中维护技能
2. 集团审核后合并（PR review）
3. 各院区节点 git pull 到共享文件系统(NFS)
4. WatchService检测变更 → 自动热加载
5. 元数据同步到PG（名称、版本、绑定关系）
```

### 2.5 MinIO只在分身阶段才需要

MinIO存储的是两类不适合Git的数据：

1. **分身学习源**（高频变化+个人隐私）：
   - 医生的邮件数据（每天新增）
   - 医生的笔记/文档（持续产生）
   - 不适合Git：不是人工编审内容，是用户原始数据流

2. **动态产物**（运行时生成）：
   - 会诊PPT文件
   - 生成的报告
   - 不适合Git：是系统产出，不是版本管理内容

```
MinIO目录结构（Phase 2引入）：

/clones/{persona_id}/
  /learning-sources/
    /emails/              ← 用户邮件数据（高频变化）
    /notes/               ← 用户笔记（高频变化）
    /documents/           ← 用户文档
  /style-model.json       ← 风格模型（系统生成）

/artifacts/
  /ppt/                   ← 会诊PPT（运行时产物）
  /reports/               ← 生成的报告（运行时产物）
```

## 3. 核心概念模型

### 3.1 Persona完整模型

```
Persona {
    id, name, displayName
    type: AGENT | CLONE
    depth: SHALLOW | DEEP

    // 身份层
    card: PersonaCard {
        avatar,           → Git仓库中的静态资源路径
        bio,              → PG字段
        personality[],    → PG JSON数组
        voiceStyle,       → PG字段
        rules[]           → PG JSON数组
    }

    // 能力层
    capability: CapabilityProfile {
        competencies: [{name, proficiency}]  → PG表
        workflows: [{name, steps[]}]         → PG表
    }

    // 技能层
    skills: SkillPortfolio {
        hardSkills[], softSkills[]           → PG字段
        skillBindings: Map<String, List<String>>  → PG关联表
    }

    // 知识层
    knowledge: KnowledgeBase {
        sources[],           → Git仓库中的文件路径
        vectorIndex,         → pgvector索引名
        faqEntries[]         → PG字段或Git文件
    }

    // 记忆层（仅CLONE/DEEP）
    memory: MemoryLayer {
        shortTerm            → Redis
        longTerm             → PG表
        styleModel           → PG字段或MinIO（Phase 2）
        emotionalState       → Redis动态更新
    }

    // Agent继承
    agentRef: AgentInfo       → 关联现有Agent
}
```

分层逻辑：
- 智能体(AGENT/SHALLOW) = AgentInfo + PersonaCard + CapabilityProfile + SkillPortfolio + KnowledgeBase
- 数字分身(CLONE/DEEP) = 以上全部 + MemoryLayer(增强) + StyleModel + 情感追踪 + 行为学习能力

### 3.2 Persona定义示例

智能体（通过API或管理后台创建，数据存PG，引用Git中的技能和知识）：

```yaml
---
name: doctor-agent
displayName: 李医生
type: AGENT
depth: SHALLOW
card:
  bio: 三甲医院内科主任医师，20年临床经验
  personality: [严谨, 耐心, 专业, 负责]
  voiceStyle: 专业但不失温和，用通俗语言解释医学术语
  rules:
    - 不替代真实就医，明确告知需线下检查时必须提醒
    - 所有诊断建议必须引用权威医学指南
competency:
  - name: 内科诊断
    proficiency: EXPERT
workflows:
  - name: 问诊流程
    steps: [症状收集→初步判断→建议检查→诊断意见→就医提醒]
skillBindings:
  内科诊断: [mdt-admission, mdt-scheduling]
knowledge:
  sources: [git://skills/mdt-admission/references/, git://knowledge/medical-guide.md]
---
你是李医生，一位经验丰富的内科主任医师...
```

数字分身（Phase 2才有）：

```yaml
---
name: clone-zhangsan
displayName: 张三的分身
type: CLONE
depth: DEEP
card:
  bio: 基于张三的知识、风格和行为模式创建的数字分身
  personality: [务实, 简洁, 注重效率]
  voiceStyle: 模仿张三的沟通风格——简短直接
memory:
  longTerm: PG表（persona_memory，按persona_id隔离）
  styleModel: PG字段或MinIO对象
  learningSources: minio://clones/clone-zhangsan/learning-sources/
---
你是张三的数字分身，代替他处理日常事务...
```

## 4. 核心服务

| 服务 | 职责 | 复用现有 |
|------|------|---------|
| PersonaRegistry | 注册/发现Persona（PG查元数据+Git/NFS加载技能） | 复用AgentRegistry扫描机制 |
| PersonaService | Persona CRUD、激活/切换、深度管理 | 复用AgentService缓存策略 |
| KnowledgeService | 知识加载、向量索引构建、RAG查询 | 新增，对接现有embedding |
| CapabilityLearningService | 从行为推断能力、更新能力档案 | 仅CLONE，新增（Phase 2） |
| StyleLearningService | 从对话/文档学习风格 | 仅CLONE，新增（Phase 2） |
| PersonaRuntime | PersonaCard+StyleModel注入system prompt | 扩展MainLoop prompt组装 |

## 5. 运行时组装流程

```
用户选择 Persona → PersonaRuntime.assemble()

Step 1: 加载基础AgentInfo → 继承工具策略、技能策略、MCP策略
Step 2: 注入PersonaCard到System Prompt → bio+personality+voiceStyle+rules
Step 3: 从Git/NFS加载技能 → 按skillBindings组装技能内容注入prompt
Step 4: 绑定KnowledgeBase → 小知识文件注入prompt，大文件→RAG检索
Step 5: 配置工具 → skillBindings动态调整ToolsPolicy
Step 6: 连接记忆层(仅DEEP) → 长期记忆+StyleModel+emotionalState
Step 7: 启动会话 → SessionService创建会话，关联PersonaId
```

MainLoop改造点（最小侵入）：

| 环节 | 改造 | 位置 |
|------|------|------|
| Prompt组装 | 插入PersonaCard+StyleModel | LoopTurn.buildPrompt() |
| 技能加载 | 从NFS读取技能包注入prompt | SkillService按需加载 |
| 工具选择 | skillBindings过滤可用工具 | ToolInvoker.filterByPersona() |
| RAG注入 | 先检索知识库再组装prompt | LoopTurn新增pre-retrieval |
| 记忆读写 | 每轮结束后写入长期记忆 | LoopTurn.afterTurn() |
| 情感追踪 | 每轮后更新emotionalState | LoopTurn.afterTurn()（Phase 2） |

## 6. 渐进式多模态路线

Phase 1: 纯文字（现有能力）
- PersonaCard定义角色身份
- SSE流推送对话
- 前端：头像+角色名+文字对话

Phase 2: 加入语音
- 新增VoiceService（TTS/ASR）
- PersonaCard新增voiceConfig
- MainLoop输出增加音频流通道

Phase 3: 加入视觉形象
- 新增AvatarService（Live2D/3D）
- PersonaCard新增avatarConfig
- EmotionalState→表情/动作映射

## 7. API设计

```
PersonaController:
  POST   /persona/create          — 创建Persona
  GET    /persona/list             — 列出可用Persona
  GET    /persona/{id}             — 获取Persona详情
  PUT    /persona/{id}             — 更新Persona配置
  DELETE /persona/{id}             — 删除Persona
  POST   /persona/{id}/activate   — 激活Persona（绑定到当前会话）
  POST   /persona/{id}/learn      — 分身：从数据源学习风格/能力（Phase 2）

KnowledgeController:
  POST   /knowledge/upload        — 上传知识文件到Git仓库
  POST   /knowledge/build-index   — 构建向量索引
  GET    /knowledge/search         — RAG检索

MemoryController (扩展):
  GET    /memory/persona/{id}     — 获取Persona的长期记忆
  POST   /memory/persona/{id}     — 写入Persona记忆
```

## 8. 部署架构

### 8.1 核心原则

- **患者数据不出内网**，全程本地推理，全链路审计留痕
- **服务器集群部署为主**，分身数据隐私隔离
- **存储无本地文件目录依赖**，全部集群级共享
- **分身部署在服务器而非本地终端**：GPU推理必须服务器，隐私通过数据隔离保障

### 8.2 三层部署

1. **中心云平台（可选）**：模型训练更新、Git仓库托管、运营监控
2. **区域/集团中间层（可选）**：集团统一Git分发、区域推理服务
3. **医院本地部署层（必须）**：AgentRT+本地LLM+PG+Git+NFS+HIS适配器

### 8.3 医院节点组件

| 组件 | 说明 |
|------|------|
| agentrt-server | Spring Boot主服务，Persona核心逻辑 |
| llm-inference | 本地模型推理（医疗微调大模型+BGE-M3） |
| postgres + pgvector | 结构化数据+向量索引 |
| git-repo | 技能包+知识文档+静态资源（clone到NFS） |
| NFS共享文件系统 | 技能运行时文件系统，所有节点共享 |
| mcp-his-adapter | HIS对接MCP Server |
| mcp-emr-adapter | EMR对接MCP Server |
| redis | 烨数据缓存 |
| minio（Phase 2） | 分身学习源+动态产物 |
| audit-log | 全链路审计日志 |

### 8.4 分身隐私隔离

服务器部署分身，通过三层隔离保障隐私：

| 层级 | 机制 | 说明 |
|------|------|------|
| **存储隔离** | 每个分身独立数据分区 | PG行级RLS或独立schema；MinIO独立bucket prefix |
| **访问隔离** | 分身只访问自己的数据 | 查询强制 WHERE persona_id=?，不可能越界 |
| **审计隔离** | 每次访问留痕 | 谁在什么时候访问了哪个分身的什么数据 |

医生对分身数据的权利：
- 可查看自己分身的全部数据存储
- 可一键清除分身数据
- 审计日志对医生开放

### 8.5 HIS集成

HIS适配器作为独立MCP Server：

```yaml
mcpServers:
  his-adapter:
    type: stdio
    command: java -jar mcp-his-adapter.jar
    args:
      - --his-url=http://his.hospital.local:8080
      - --his-auth=oauth2
      - --allowed-operations=read-only
```

每家医院HIS接口不同，只需配置不同MCP Server，AgentRT本体不变。

### 8.6 LLM三层模型架构

| 层级 | 模型 | 用途 | 部署位置 |
|------|------|------|---------|
| 专业层 | 医疗微调大模型 | 诊断建议、病历分析 | 医院本地GPU |
| 通用层 | 通用大模型 | 日常对话、知识问答 | 本地或集团推理池 |
| 轻量层 | 小模型(1-3B) | 分类、提取、意图识别 | 本地CPU |

### 8.7 单医院 vs 医院集团

| 场景 | 单医院 | 医院集团 |
|------|--------|---------|
| 部署单元 | 一套AgentRT+本地LLM | 每院区一套，集团中心管理 |
| 技能/知识管理 | Git本地仓库 | 集团Git仓库→各院区pull |
| HIS对接 | 单一适配器 | 每院区独立适配器 |
| 模型资源 | 本地GPU | 集团推理池+院区本地 |

## 9. 审计合规

全链路留痕：

```java
AuditLog {
    id, sessionId, personaId, timestamp
    userInput, inputSource
    aiOutput, referencedKnowledge[], referencedPatientData[]
    toolCalls[], hisOperations[]
    humanConfirmation
    userId, department, approvedBy?
}
```

## 10. 产品路线图

### Phase 1 — 智能体 MVP（3-4个月）

交付：
- PersonaRegistry + PersonaService
- PersonaCard + system prompt组装
- KnowledgeService + 基础RAG
- 存储层（PG + pgvector + Git + NFS + Redis）
- 医院本地Docker Compose部署
- HIS MCP适配器（1家医院）
- 审计日志基础版
- 2-3个预置智能体（基于现有mdt技能）
- 纯文字对话前端

里程碑：M1模型+Registry → M2知识+RAG → M3首家医院试点 → M4 MVP验收

### Phase 2 — 数字分身 + 语音（4-5个月）

交付：
- MinIO引入（分身学习源+动态产物）
- StyleLearningService + CapabilityLearningService
- MemoryLayer增强（长期记忆+情感追踪）
- 分身隐私隔离机制
- TTS/ASR集成
- 集团Git分发机制
- 审计增强版
- 管理后台

里程碑：M1分身核心+MinIO → M2语音集成 → M3 3-5家医院推广 → M4分身试点

### Phase 3 — 视觉形象 + 规模化（5-6个月）

交付：
- AvatarService（Live2D/3D）
- EmotionalState→表情映射
- 患者端交互（可选）
- 多医院集团部署平台
- 全多模态交互

里程碑：M1形象集成 → M2集团平台 → M3 10+家医院 → M4正式发布

## 11. 技术风险与应对

| 风险 | 应对 |
|------|------|
| 本地LLM医疗能力不足 | 医疗微调模型+RAG增强；标注"AI辅助，非最终诊断" |
| HIS接口差异大 | MCP适配器模板化；核心接口标准化，差异配置化 |
| 医生不信任AI | 人机协同：AI建议+医生确认；透明展示知识来源 |
| 合规审计要求变化 | 审计日志可扩展设计；关注政策动态 |
| GPU资源不足 | 三层模型分流；小模型处理轻量任务 |
| 分身隐私风险 | 三层隔离（存储+访问+审计）；医生可查看/清除自己数据 |

## 12. 需求汇总

### 产品需求

| # | 需求 | 优先级 | 阶段 |
|---|------|--------|------|
| 1 | 智能体角色定义（PersonaCard：身份、性格、语气、规则） | P0 | Phase 1 |
| 2 | 智能体能力档案（competency + workflow） | P0 | Phase 1 |
| 3 | 智能体技能绑定（skillBindings → AgentRT现有技能体系） | P0 | Phase 1 |
| 4 | 智能体知识库（RAG检索增强） | P0 | Phase 1 |
| 5 | Persona激活与切换（绑定到会话） | P0 | Phase 1 |
| 6 | HIS系统集成（MCP适配器） | P0 | Phase 1 |
| 7 | 审计日志（全链路留痕） | P0 | Phase 1 |
| 8 | 数字分身记忆层（长期记忆+情感追踪） | P1 | Phase 2 |
| 9 | 数字分身风格学习（StyleModel） | P1 | Phase 2 |
| 10 | 数字分身能力学习（行为推断能力） | P1 | Phase 2 |
| 11 | 分身学习源数据管理（MinIO） | P1 | Phase 2 |
| 12 | 分身隐私隔离（存储+访问+审计三层） | P1 | Phase 2 |
| 13 | 语音交互（TTS/ASR） | P1 | Phase 2 |
| 14 | 管理后台（Persona配置、权限、统计） | P1 | Phase 2 |
| 15 | 视觉形象（Live2D/3D） | P2 | Phase 3 |
| 16 | 多医院集团部署管理 | P2 | Phase 3 |
| 17 | 患者端交互 | P2 | Phase 3 |

### 技术需求

| # | 需求 | 优先级 | 阶段 |
|---|------|--------|------|
| 1 | Persona数据模型与PG表设计 | P0 | Phase 1 |
| 2 | PersonaRegistry/Service（扩展AgentRegistry） | P0 | Phase 1 |
| 3 | PersonaRuntime（prompt组装+技能加载） | P0 | Phase 1 |
| 4 | KnowledgeService（向量索引+RAG） | P0 | Phase 1 |
| 5 | 技能Git仓库管理+热加载 | P0 | Phase 1 |
| 6 | 医院部署方案（Docker Compose：PG+Redis+NFS+AgentRT+LLM） | P0 | Phase 1 |
| 7 | HIS MCP适配器开发框架 | P0 | Phase 1 |
| 8 | MainLoop prompt组装改造（PersonaCard注入） | P0 | Phase 1 |
| 9 | MinIO集成（分身学习源+动态产物） | P1 | Phase 2 |
| 10 | StyleLearningService + CapabilityLearningService | P1 | Phase 2 |
| 11 | 分身数据隔离（PG RLS + MinIO bucket隔离） | P1 | Phase 2 |
| 12 | VoiceService（TTS/ASR集成） | P1 | Phase 2 |
| 13 | AvatarService（形象驱动） | P2 | Phase 3 |

### 存储需求

| # | 需求 | 优先级 | 阶段 |
|---|------|--------|------|
| 1 | PG：persona、capability、skill_binding、knowledge_ref表 | P0 | Phase 1 |
| 2 | PG(pgvector)：知识向量索引 | P0 | Phase 1 |
| 3 | Git仓库：技能包（SKILL.md+references+scripts+config） | P0 | Phase 1 |
| 4 | Git仓库：知识文档+头像等静态资源 | P0 | Phase 1 |
| 5 | NFS共享文件系统：技能运行时文件系统 | P0 | Phase 1 |
| 6 | Redis：会话状态+emotionalState缓存 | P0 | Phase 1 |
| 7 | PG：分身记忆表（persona_memory） | P1 | Phase 2 |
| 8 | MinIO：分身学习源数据 | P1 | Phase 2 |
| 9 | MinIO：动态产物（PPT/报告） | P1 | Phase 2 |

### 部署需求

| # | 需求 | 优先级 | 阶段 |
|---|------|--------|------|
| 1 | 医院内网服务器集群部署（AgentRT+LLM+PG+Redis+NFS） | P0 | Phase 1 |
| 2 | Docker Compose编排 | P0 | Phase 1 |
| 3 | 技能Git仓库初始化与自动clone | P0 | Phase 1 |
| 4 | HIS MCP适配器配置化部署 | P0 | Phase 1 |
| 5 | 审计日志服务 | P0 | Phase 1 |
| 6 | LLM三层模型推理服务部署 | P0 | Phase 1 |
| 7 | MinIO部署（分身数据+动态产物） | P1 | Phase 2 |
| 8 | 分身隐私隔离配置 | P1 | Phase 2 |
| 9 | 集团Git分发机制 | P1 | Phase 2 |
| 10 | 多院区统一管理平台 | P2 | Phase 3 |