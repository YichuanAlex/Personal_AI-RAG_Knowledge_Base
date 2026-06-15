/**
 * chatmsg Vue 版中文文案字典
 *
 * 参照 Solid 版 frontend/src/runtime/i18n/ZhDictionary.ts 的结构，
 * 聚合各域片段为单一扁平 dict，供 LanguageContext / 测试页面引用。
 *
 * 使用方式：
 *   import { ZhDictionary } from "./ZhDictionary"
 *   const t = (k: string) => ZhDictionary.dict[k] ?? k
 */
export class ZhDictionary {
  static readonly dict: Record<string, string> = {
    // ─── 工具名（与 agt2java 内置 @Tool name 对齐，见 BuiltinToolRegistrationTest）───
    "ui.tool.read": "读取文件",
    "ui.tool.loaded": "已加载",
    "ui.tool.list": "列出目录",
    "ui.tool.glob": "文件搜索",
    "ui.tool.grep": "内容搜索",
    "ui.tool.websearch": "网页搜索",
    "ui.tool.codesearch": "代码检索",
    "ui.tool.webfetch": "网页获取",
    "ui.tool.shell": "Bash终端",
    "ui.tool.edit": "编辑文件",
    "ui.tool.write": "写入文件",
    "ui.tool.multiedit": "多处编辑",
    "ui.tool.patch": "应用补丁",
    "ui.tool.batch": "批量调用",
    "ui.tool.mcpStatus": "MCP 状态",
    "ui.tool.memoryGet": "记忆读取",
    "ui.tool.memoryAppend": "记忆追加",
    "ui.tool.memoryWrite": "记忆写入",
    "ui.tool.memorySearch": "记忆检索",
    "ui.tool.memoryList": "记忆列表",
    "ui.tool.todos": "待办",
    "ui.tool.todos.read": "读取待办",
    "ui.tool.agent": "智能体",
    "ui.tool.planEnter": "进入规划",
    "ui.tool.planExit": "退出规划",
    "ui.tool.skill": "技能",
    "ui.tool.lsp": "LSP",
    "ui.tool.dbQuery": "数据库查询",
    "ui.tool.dbStatus": "数据库状态",
    "ui.tool.dbSchema": "表结构索引",
    "ui.tool.dbHelp": "表结构详情",
    "ui.tool.askQuestion": "向用户提问",
    "ui.tool.askQuestion.badgeAnswered": "已回答",
    "ui.tool.askQuestion.expand": "展开回答",
    "ui.tool.askQuestion.collapse": "收起回答",
    "ui.tool.displaySurface": "展示表单",
    "ui.tool.awaitSurface": "等待交互",
    "ui.tool.questions": "问题",
    "ui.tool.invalid": "无效工具",
    "ui.tool.batch.subtitle": "{{count}} 项",
    "ui.tool.batch.summary": "成功 {{success}} / 失败 {{fail}}",
    "ui.tool.askQuestion.subtitleAnswered": "已回答 {{count}} 个问题",
    "ui.tool.askQuestion.subtitlePending": "{{count}} 个问题",
    "ui.tool.awaitSurface.subtitleAnswered": "已回答",

    // ─── 消息部件 ───
    "ui.messagePart.title.edit": "编辑",
    "ui.messagePart.title.write": "写入",
    "ui.messagePart.write.running": "正在写入 {{file}}",
    "ui.messagePart.write.completed": "已写入 {{file}}",
    "ui.messagePart.filePreview.enlarge": "放大预览",
    "ui.messagePart.filePreview.export": "导出文档",
    "ui.messagePart.filePreview.close": "关闭预览",
    "ui.messagePart.edit.running": "正在编辑 {{file}}",
    "ui.messagePart.edit.completed": "已编辑 {{file}}",
    "ui.messagePart.option.typeOwnAnswer": "输入自己的答案",
    "ui.messagePart.review.title": "检查你的答案",

    // ─── 消息操作 ───
    "ui.message.copy": "复制",
    "ui.message.copied": "已复制",
    "ui.message.expand": "展开",
    "ui.message.collapse": "收起",
    "ui.message.attachment.alt": "附件",
    "ui.message.fileCard.aria": "用户上传的文档附件：{{name}}",

    // ─── 会话轮次 ───
    "ui.sessionTurn.summary.response": "回复",
    "ui.sessionTurn.steps.show": "显示步骤",
    "ui.sessionTurn.steps.hide": "隐藏步骤",
    "ui.sessionTurn.status.consideringNextSteps": "正在考虑下一步",
    "ui.sessionTurn.status.gatheringThoughts": "正在整理思路",
    "ui.sessionTurn.status.delegating": "正在委派工作",
    "ui.sessionTurn.status.planning": "正在规划下一步",
    "ui.sessionTurn.status.gatheringContext": "正在收集上下文",
    "ui.sessionTurn.status.searchingCodebase": "正在检索代码库",
    "ui.sessionTurn.status.searchingWeb": "正在网页检索",
    "ui.sessionTurn.status.makingEdits": "正在修改",
    "ui.sessionTurn.status.runningCommands": "正在运行命令",
    "ui.sessionTurn.status.thinking": "思考中",
    "ui.sessionTurn.retry.retrying": "重试中",
    "ui.sessionTurn.retry.inSeconds": "{{seconds}} 秒后",
    "ui.sessionTurn.diff.showMore": "显示更多更改",

    // ─── 路线 1：上下文工具折叠组 ───
    "ui.sessionTurn.contextGroup.readFiles": "读取 {{count}} 个文件",
    "ui.sessionTurn.contextGroup.searches": "文件/内容检索 {{count}} 次",
    "ui.sessionTurn.contextGroup.lists": "列举 {{count}} 个目录",
    "ui.sessionTurn.contextGroup.collected": "已收集 {{count}} 项",
    "ui.sessionTurn.contextGroup.separator": "、",

    // ─── 路线 1：MCP 外部工具折叠组（按 server 聚合） ───
    "ui.sessionTurn.mcpGroup.calledServer": "调用 {{server}} {{count}} 次",

    // ─── 路线 1：reasoning 折叠摘要 ───
    "ui.sessionTurn.reasoning.thoughtFor": "已思考 {{seconds}} 秒",
    "ui.sessionTurn.reasoning.thinking": "思考中…",
    "ui.sessionTurn.reasoning.expand": "展开思考过程",
    "ui.sessionTurn.reasoning.collapse": "收起思考过程",

    // ─── 路线 B：过程视口 ───
    "ui.sessionTurn.process.expand": "展开执行过程",
    "ui.sessionTurn.process.collapse": "收起执行过程",
    "ui.sessionTurn.process.title": "推理过程",
    "ui.sessionTurn.process.phase.awaiting": "思考中",
    "ui.sessionTurn.process.phase.reasoning": "推理中",
    "ui.sessionTurn.process.phase.tooling": "正在调用工具",
    "ui.sessionTurn.process.phase.continuing": "处理中",
    "ui.sessionTurn.process.subtitlePending": "等待您的操作",
    "ui.sessionTurn.surface.error.missing": "未指定有效的 formId，无法从模板目录加载。请让智能体使用目录中的表单名（如「8.门诊记录」）重新调用。",
    "ui.sessionTurn.surface.error.placeholder": "表单标识无效（{{formId}}），智能体可能未正确传入 formId 或 surfaceId。",
    "ui.sessionTurn.surface.error.fetchFailed": "表单「{{formId}}」加载失败：{{detail}}",
    "ui.sessionTurn.surface.error.notFound": "表单「{{formId}}」不存在或未发布到当前环境。",
    "ui.sessionTurn.surface.error.loadPartial": "部分数据未加载完整（code={{code}}），已展示已有内容。",
    "ui.sessionTurn.surface.error.loadFailed": "远程数据加载失败：{{detail}}，已展示表单与本地已有字段。",
    "ui.sessionTurn.surface.error.businessParamsFailed": "业务参数推理失败：{{detail}}，已展示表单骨架。",
    "ui.sessionTurn.action.title": "待您确认",
    "ui.sessionTurn.action.title.confirm": "待您确认",
    "ui.sessionTurn.action.title.question": "待您回答",
    "ui.sessionTurn.action.title.permission": "权限确认",
    "ui.sessionTurn.process.summaryEmpty": "已执行若干步骤",
    "ui.sessionTurn.activityBand.editFile": "编辑 {{file}}",
    "ui.sessionTurn.activityBand.editedFiles": "编辑 {{count}} 个文件",
    "ui.sessionTurn.activityBand.createdFiles": "创建 {{count}} 个文件",
    "ui.sessionTurn.activityBand.ranCommands": "运行 {{count}} 条命令",
    "ui.sessionTurn.activityBand.answeredQuestions": "已回答 {{count}} 个问题",
    "ui.sessionTurn.activityBand.plannedSteps": "规划 {{count}} 个步骤",
    "ui.sessionTurn.activityBand.runCommand": "运行命令",
    "ui.sessionTurn.activityBand.skill": "调用技能",
    "ui.sessionTurn.activityBand.calledSkills": "调用技能 {{count}} 次",

    // ─── 补丁操作 ───
    "ui.patch.action.created": "创建",
    "ui.patch.action.deleted": "删除",
    "ui.patch.action.moved": "移动",
    "ui.patch.action.patched": "修改",

    // ─── 问答 ───
    "ui.question.subtitle.answered": "已回答",
    "ui.question.review.notAnswered": "(未回答)",
    "ui.question.multiHint": "(可多选)",
    "ui.question.custom.placeholder": "输入自定义答案",

    // ─── 通用 ───
    "ui.common.file.one": "个文件",
    "ui.common.file.other": "个文件",
    "ui.common.confirm": "确认",
    "ui.common.add": "添加",
    "ui.common.submit": "提交",
    "ui.common.cancel": "取消",
    "ui.common.dismiss": "忽略",
    "ui.common.next": "下一步",
    "ui.common.question.one": "个问题",
    "ui.common.question.other": "个问题",

    // ─── 权限 ───
    "ui.permission.deny": "拒绝",
    "ui.permission.allowAlways": "始终允许",
    "ui.permission.allowOnce": "仅此一次",

    // ─── Surface / Question 被用户关闭 ───
    "ui.surface.dismissed": "用户已关闭该交互",

    // ─── 表格 ───
    "ui.table.maximize": "最大化",
    "ui.table.minimize": "最小化",
    "ui.table.exportExcel": "导出 Excel",
    "ui.table.exportPDF": "导出 PDF",

    // ─── 错误 ───
    "ui.error.operationAborted": "操作已中止",
    "ui.error.streamTimeout": "{{tool}} 响应超时，请稍后重试",
    "ui.error.networkError": "{{tool}} 网络连接异常，请稍后重试",
    "ui.error.rateLimit": "{{tool}} 请求过于频繁，请稍后重试",
    "ui.error.serviceUnavailable": "服务暂时不可用，请稍后重试",
    "ui.error.toolUnavailable": "{{tool}} 服务暂时不可用，请稍后重试",
    "ui.error.operationCancelled": "操作已取消",

    // ─── Shell / 通用 UI ───
    "common.goBack": "返回",
    "common.moreOptions": "更多",
    "common.rename": "重命名",
    "common.delete": "删除",
    "common.requestFailed": "请求失败",
    "prompt.loading": "加载中…",
    "prompt.placeholder": "输入消息…",
    "prompt.sendAria": "发送消息",
    "prompt.abortAria": "停止生成",
    "prompt.attach.add": "添加附件",
    "prompt.attach.removeAria": "移除附件",
    "prompt.attach.tooMany": "单条消息最多添加 5 个附件",
    "prompt.attach.totalTooLarge": "附件总体积过大",
    "prompt.toolbar.todo": "待办",
    "prompt.toolbar.subAgent": "子代理",
    "prompt.toolbar.diffFile": "Diff",
    "prompt.datasource.empty": "数据源",
    "prompt.datasource.listEmpty": "无可用数据源",
    "prompt.datasource.switchNotice": "数据源已切换",
    "prompt.skill.empty": "技能",
    "prompt.skill.emptyHint": "当前智能体/分身未绑定技能",
    "prompt.skill.listEmpty": "当前智能体/分身未绑定技能",
    "prompt.skill.search": "搜索技能",
    "prompt.skill.import": "导入技能",
    "prompt.skill.importHint": "导入技能（即将上线）",
    "prompt.skill.chipRemove": "移除技能",
    "prompt.skill.count": "{{count}} 技能",
    "prompt.connector.empty": "连接器",
    "prompt.connector.emptyHint": "当前智能体/分身未绑定连接器",
    "prompt.connector.listEmpty": "当前智能体/分身未绑定连接器",

    // ─── 会话 ───
    "session.messages.loading": "正在加载消息…",
    "session.messages.loadEarlier": "加载更早的消息",
    "session.messages.renderEarlier": "显示更早的消息",
    "session.messages.loadingEarlier": "正在加载更早的消息…",
    "session.review.filesChanged": "个文件变更",
    "session.review.empty": "此会话暂无更改",
    "session.review.loadingChanges": "正在加载更改…",
    "session.tab.session": "会话",
    "session.tab.review": "审查",
    "session.delete.title": "删除会话",
    "session.delete.confirm": "删除此会话？",
    "session.delete.failed.title": "删除会话失败",
    "session.delete.button": "删除",
  }
}