// 灵犀设计稿 Mock 数据 — 全量从 agt_client_design/src/app/App.tsx 提取
// 类型定义 + 数据常量

// ===== 类型定义 =====

export interface Thread {
  id: number
  title: string
  project: string
  status: string
  updated: string
  preview: string
  assignees: string[]
  priority: string
}

export interface ProjectGroup {
  name: string
  sessions: { id: string; title: string; updated: string }[]
}

export interface ThreadMessage {
  id: number
  type: 'assistant' | 'tool' | 'persona' | 'user'
  author: string
  label: string
  content: string
  time: string
}

export interface Participant {
  name: string
  role: string
  kind: string
  status: string
}

export interface TaskChecklistItem {
  label: string
  done: boolean
}

export interface ExecutionLog {
  id: number
  text: string
  status: string
}

export interface Agent {
  name: string
  desc: string
  tags: string[]
  model: string
  status: string
  space: string
}

export interface Persona {
  name: string
  desc: string
  tags: string[]
  tone: string
  space: string
}

export interface AgentTeam {
  name: string
  desc: string
  members: string
  status: string
}

export interface Skill {
  name: string
  desc: string
  status: string
}

export interface CapabilityRow {
  name: string
  desc: string
  prompt: string
}

export interface Connector {
  name: string
  desc: string
  status: string
}

export interface Automation {
  name: string
  trigger: string
  owner: string
  status: string
  result: string
}

export interface FileItem {
  name: string
  meta: string
  icon: string // icon name for lucide
}

export interface MemoryItem {
  title: string
  content: string
  source: string
  updated: string
}

export interface NavItem {
  id: 'agents' | 'skills' | 'automation' | 'knowledge' | 'more'
  label: string
  hint: string
  icon: string // lucide icon name
}

// ===== 数据常量 =====

export const THREADS: Thread[] = [
  {
    id: 1,
    title: 'Q3 竞品分析汇报',
    project: '市场增长组',
    status: 'in_progress',
    updated: '刚刚',
    preview: '市场情报雷达已完成价格带比对，等待你确认汇报口径。',
    assignees: ['市场情报雷达', '专业顾问'],
    priority: '高优先级',
  },
  {
    id: 2,
    title: 'CRM 迁移风险梳理',
    project: '增长平台迁移',
    status: 'waiting',
    updated: '12 分钟前',
    preview: '需要补充双写期间的数据回滚策略。',
    assignees: ['数据清洗流水线', '架构顾问'],
    priority: '待确认',
  },
  {
    id: 3,
    title: '客户复盘邮件草稿',
    project: '售前支持',
    status: 'done',
    updated: '38 分钟前',
    preview: '创意伙伴已生成三版邮件结构，最佳版本已标注。',
    assignees: ['创意伙伴'],
    priority: '已完成',
  },
  {
    id: 4,
    title: '周会纪要分发',
    project: '个人空间',
    status: 'running',
    updated: '1 小时前',
    preview: '自动化正在同步飞书并生成待办摘要。',
    assignees: ['周报自动撰写', '默认会话'],
    priority: '执行中',
  },
]

export const PROJECT_GROUPS: ProjectGroup[] = [
  {
    name: '市场增长组',
    sessions: [
      { id: 'mkt-brief', title: '竞品价格资料库', updated: '今天' },
      { id: 'mkt-review', title: '客户反馈复盘', updated: '昨天' },
      { id: 'mkt-assets', title: '汇报制品归档', updated: '上周' },
    ],
  },
  {
    name: '增长平台迁移',
    sessions: [
      { id: 'crm-plan', title: '双写方案讨论', updated: '2天前' },
      { id: 'crm-risk', title: '回滚风险清单', updated: '5天前' },
    ],
  },
  {
    name: '个人空间',
    sessions: [
      { id: 'personal-weekly', title: '周会纪要归档', updated: '1天前' },
      { id: 'personal-prompts', title: '常用任务模板', updated: '3天前' },
      { id: 'personal-notes', title: '个人偏好记录', updated: '上周' },
    ],
  },
]

export const THREAD_MESSAGES: ThreadMessage[] = [
  {
    id: 1,
    type: 'assistant',
    author: '灵犀会话',
    label: '默认入口',
    content: '我已接续你昨天的竞品汇报任务，并把价格带、功能差异和免费层策略整理成一条主线。',
    time: '14:08',
  },
  {
    id: 2,
    type: 'tool',
    author: '市场情报雷达',
    label: '智能体执行',
    content: '抓取了 8 家竞品近 30 天的定价调整、活动页变更和口碑摘要，生成《Q3-价格带对比表》。',
    time: '14:10',
  },
  {
    id: 3,
    type: 'persona',
    author: '专业顾问',
    label: '分身审阅',
    content: '建议汇报里把"免费层劣势"改成"中小客户转化门槛"，语气更利于商务沟通。',
    time: '14:12',
  },
  {
    id: 4,
    type: 'user',
    author: '你',
    label: '需求补充',
    content: '把价格策略做成适合总监汇报的一页表格，再补一句我们应该怎么应对。',
    time: '14:13',
  },
  {
    id: 5,
    type: 'assistant',
    author: '灵犀会话',
    label: '待你确认',
    content: '我会让市场情报雷达产出表格，再由专业顾问压缩成汇报口径。确认后会同步到工作空间。',
    time: '14:13',
  },
]

export const PARTICIPANTS: Participant[] = [
  { name: '灵犀会话', role: '默认入口', kind: 'assistant', status: '在线' },
  { name: '市场情报雷达', role: '智能体', kind: 'agent', status: '执行中' },
  { name: '专业顾问', role: '数字分身', kind: 'persona', status: '待审阅' },
]

export const TASK_CHECKLIST: TaskChecklistItem[] = [
  { label: '抓取竞品最新定价页', done: true },
  { label: '整理可汇报表格', done: true },
  { label: '补充应对建议', done: false },
  { label: '同步到工作空间', done: false },
]

export const EXECUTION_LOGS: ExecutionLog[] = [
  { id: 1, text: '市场情报雷达抓取了 8 家竞品定价页', status: 'done' },
  { id: 2, text: '数据透视技能生成价格带对比表', status: 'done' },
  { id: 3, text: '专业顾问审阅了汇报口径', status: 'done' },
  { id: 4, text: '等待你确认是否沉淀到工作空间', status: 'pending' },
]

export const AGENTS: Agent[] = [
  { name: '市场情报雷达', desc: '抓取竞品动态并形成简报', tags: ['市场', '研究'], model: 'GPT-4o', status: '运行中', space: '市场情报雷达空间' },
  { name: '数据清洗流水线', desc: '负责 CRM 去重、补全和规范化', tags: ['数据', 'ETL'], model: '通义千问', status: '空闲', space: '数据清洗空间' },
  { name: '周报自动撰写', desc: '基于任务进展生成周报草稿', tags: ['写作', '协同'], model: 'GPT-4o', status: '运行中', space: '周报资料空间' },
]

export const PERSONAS: Persona[] = [
  { name: '专业顾问', desc: '商业分析与管理汇报口径', tags: ['分析', '汇报'], tone: '严谨克制', space: '专业顾问空间' },
  { name: '创意伙伴', desc: '创意发散与表达优化', tags: ['创意', '内容'], tone: '灵感驱动', space: '创意伙伴空间' },
  { name: '架构顾问', desc: '架构判断与实现路线评估', tags: ['架构', '研发'], tone: '直接清晰', space: '架构顾问空间' },
]

export const AGENT_TEAMS: AgentTeam[] = [
  { name: '市场分析小组', desc: '市场情报雷达 + 专业顾问，适合竞品研究和汇报产出。', members: '2 个对象', status: '推荐' },
  { name: '交付复盘小组', desc: '数据清洗流水线 + 架构顾问，适合迁移、巡检和风险复盘。', members: '2 个对象', status: '团队' },
  { name: '内容增长小组', desc: '周报自动撰写 + 创意伙伴，适合内容计划和发布复盘。', members: '2 个对象', status: '团队' },
]

export const SKILLS: Skill[] = [
  { name: '网页检索', desc: '抓取网页、新闻与公开资料', status: '已启用' },
  { name: '文档生成', desc: '生成汇报、纪要、邮件和周报', status: '已启用' },
  { name: '数据透视', desc: 'CSV 与表格清洗、统计、透视', status: '试运行' },
]

export const CAPABILITY_ROWS: CapabilityRow[] = [
  { name: '竞品追踪', desc: '持续抓取竞品动态、定价页变化和活动策略，沉淀到当前工作空间资料。', prompt: '帮我看本周竞品有什么变化' },
  { name: '价格带分析', desc: '对比套餐、免费层、权益边界和转化门槛，输出可汇报的表格。', prompt: '把价格策略整理成一页表格' },
  { name: '口碑摘要', desc: '聚合访谈、评论和工单反馈，提炼高频问题与机会点。', prompt: '客户最近最在意什么' },
  { name: '汇报生成', desc: '把分析结论压缩成管理层可读的结构、口径和下一步建议。', prompt: '生成总监汇报版本' },
  { name: '复盘诊断', desc: '回看已完成任务的过程、素材和结论，标注遗漏与可复用规则。', prompt: '为什么这次转化没有提升' },
]

export const CONNECTORS: Connector[] = [
  { name: '飞书', desc: '消息、文档、日历与任务同步', status: '已连接' },
  { name: '企业微信', desc: '消息通知与群聊推送', status: '已连接' },
  { name: 'GitHub', desc: '仓库、PR、Issue 与提交分析', status: '待授权' },
]

export const AUTOMATIONS: Automation[] = [
  { name: '竞品日报生成', trigger: '每天 08:00', owner: '市场情报雷达', status: 'active', result: '最近一次成功' },
  { name: 'CRM 数据同步巡检', trigger: '每小时', owner: '数据清洗流水线', status: 'paused', result: '上次失败需复核' },
  { name: '周会纪要自动分发', trigger: '会议结束后', owner: '默认会话', status: 'active', result: '等待飞书回执' },
]

export const FILES: FileItem[] = [
  { name: 'Q3 竞品分析汇报.md', meta: '市场增长组 · 今天更新', icon: 'FileText' },
  { name: '价格带对比表.xlsx', meta: '工作线程产物 · 14:10', icon: 'FileText' },
  { name: '用户访谈摘要.png', meta: '研究素材 · 昨天', icon: 'Image' },
  { name: '资料归档', meta: '文件夹 · 28 个文件', icon: 'FolderOpen' },
]

export const MEMORIES: MemoryItem[] = [
  { title: '汇报偏好', content: '你更喜欢表格化结论和一句话建议并排展示。', source: '专业顾问', updated: '今天' },
  { title: '空间背景', content: 'Q3 重点关注免费层转化与中型客户留存。', source: '市场情报雷达', updated: '今天' },
  { title: '协作习惯', content: '任务产物需要同步进当前工作空间再通知相关成员。', source: '默认会话', updated: '昨天' },
]

export const NAV: NavItem[] = [
  { id: 'agents', label: '智能体', hint: '执行/分身', icon: 'Bot' },
  { id: 'skills', label: '技能', hint: '工具能力', icon: 'Zap' },
  { id: 'automation', label: '自动化', hint: '定时任务', icon: 'Clock3' },
  { id: 'knowledge', label: '知识库', hint: 'RAG 检索', icon: 'BookOpen' },
  { id: 'more', label: '更多', hint: '连接/设置', icon: 'Sparkles' },
]
