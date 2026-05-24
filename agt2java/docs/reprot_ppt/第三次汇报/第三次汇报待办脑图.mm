<?xml version="1.0" encoding="UTF-8"?>
<map version="1.0.1">
<node ID="e98be88cf3e39e22" TEXT="灵犀智能体平台 · 第三次汇报待办（大白话版）">
<node ID="85ed7473a67ba01a" TEXT="1. 整体架构：怎么部署、怎么管配置">
<node ID="58809334b0a6a247" TEXT="gentcc 配置中心：网页版配置管理界面，能在线编辑、灰度发布（先给几台试）、出问题一键回滚、变更通知到钉钉/企微"/>
<node ID="d5df5677e004693d" TEXT="热加载：改完配置不用重启，30秒自动生效；能检测具体哪个目录变了，只刷新变的部分"/>
<node ID="656852e0f60db4f6" TEXT="敏感信息保护：数据库密码、API Key 不能明文写配置文件里，用 Vault 或环境变量注入"/>
<node ID="ef6dc73a28b9d7f7" TEXT="灰度发布：先在 staging 分支测试，验证没问题再合到 main 全量发布"/>
<node ID="ea35fd612a19b4b8" TEXT="分身分配：所有分身全量加载到每个节点还是按区域分片？注册表要能动态更新"/>
<node ID="dd887a545a05e472" TEXT="长连接：SSE/WebSocket 超时 300 秒，Nginx 配 upgrade 头"/>
<node ID="1f0f3b71394c5c5f" TEXT="支撑服务：PG、Milvus、MinIO、Prometheus 正式部署+监控集成"/>
</node>
<node ID="ab1dfdcb57be5f48" TEXT="2. 推理引擎：AI 怎么思考、怎么自我修复">
<node ID="31f0d3ec5e7e1653" TEXT="L1 主循环加固：用不可变状态对象替代散落变量；错误统一分类决定咋处理；预算线程安全能退款；终止前 Hook 可拦截"/>
<node ID="77ab56c0f34fc0b1" TEXT="L2 单轮增强：工具在流式输出中并发执行；可恢复报错先不告诉用户自己修；幻觉自动修 3 次；参数 JSON 不对自动修 3 次；模型挂了换备用"/>
<node ID="72fd5aee7d90a8ed" TEXT="L3 流式输出：边想边说模式，像老师直播解题一样逐步推送"/>
<node ID="b7e06609b511b617" TEXT="压缩增强：L0 限制单工具输出量、L1 逐条裁剪、L5 紧急折叠；压缩完校验质量；有恢复管道"/>
<node ID="0c1538e3f2ab9a29" TEXT="安全：Shell 命令注入扫描拦截；循环调用 3 次警告 5 次强制停；子 Agent 不能无限套娃"/>
<node ID="866ef8b7e9103a73" TEXT="自改进：后台偷偷开子 Agent 整理笔记（提取记忆、改进技能）；每轮循环采集指标"/>
<node ID="1f6bed2db86c7c42" TEXT="Q4 多模型路由：按场景选模型（省钱/快速/高质量），挂了自动换；管预算+多租户隔离+A/B 测试"/>
</node>
<node ID="a6f7939caa97f244" TEXT="3. 工具设计：AI 能用哪些工具、怎么管">
<node ID="ff86cebf0501d03d" TEXT="MCP 搜索引擎：轻量搜索引擎，AI 按需搜工具不一次性全给，省 80%+ token"/>
<node ID="78d051aa183e8572" TEXT="MCP 命令行：ihs-mcp 脱离 Agent 独立运行，支持 list/call/search/serve"/>
<node ID="121f24cf85ff0de7" TEXT="渐进式披露：always/auto:N/off 三种模式，记住已发现的工具避免重复推送"/>
<node ID="0e4b14d11e9cabc1" TEXT="插件系统：4 种来源加载，7 种注册方式，可标记 optional、可 override"/>
<node ID="c0e6e6be7ec0ed73" TEXT="安全护栏：循环熔断+注入扫描+SHA256 校验+凭据自动剥离"/>
<node ID="5117763ff9a3e11d" TEXT="策略叠加：6 层（Profile→Platform→Agent→Sandbox→User→alsoAllow），deny 最高优先"/>
<node ID="6e4007ecd27e76ab" TEXT="工具补充：[P1] notebook/plan  [P2] vision/browser  [P3] delegate/computer_use"/>
</node>
<node ID="5c9deb1b079720eb" TEXT="4. 压缩方案：上下文太长怎么办">
<node ID="d5798658676bf192" TEXT="L0 限制输出：单工具结果最多占 30%，超出存硬盘+留 2K 预览"/>
<node ID="200f7e712ddfd21f" TEXT="L1 裁剪旧内容：占一小半→留头尾各 1500 字；占一大半→整段删留标记；保护最新 3 条；5 分钟缓存不删"/>
<node ID="118ff9584a0dba23" TEXT="L2 扔旧工具结果：1 小时没用或数量超了的删掉，只保留最近 5 条"/>
<node ID="7370c718600c06f3" TEXT="L3 写长期记忆：每会话只做 1 次，让模型自己把重要内容存记忆"/>
<node ID="766cc47589b60851" TEXT="L4 压缩成摘要：前 70% 压成摘要+后 30% 保留原文，重试不超过 3 次，失败 3 次跳过"/>
<node ID="a886d149cce8b02f" TEXT="L5 紧急折叠：超 5K 字全部折叠成标记，只留 system+最近 5 条+记忆，PTL 重试不超过 3 次"/>
<node ID="7356d600a60de811" TEXT="恢复管道：压缩完自动恢复最近文件、技能、计划、记忆、状态，再校验完整性"/>
<node ID="ca4fade91114724c" TEXT="Token 估算：精度升级、去掉硬编码阈值、70/30 切割比例自适应"/>
</node>
<node ID="c5fddab2f01ea359" TEXT="5. 记忆方案：AI 怎么记住、怎么回想">
<node ID="25247c593ddb23f7" TEXT="L6 工具层：新增 memory_delete 删除、memory_validate 检查过时；四类记忆参数+混合搜索升级"/>
<node ID="7a841ff2f1f7a928" TEXT="L5 门面层：写入前安全扫描、后台自动从对话提取记忆、定期合并同类记忆"/>
<node ID="189710a7f49a3dd7" TEXT="L4 服务层：统一走 Factory；混合搜索=向量+全文+重排序；智能预加载最多 5 条；MEMORY.md 索引；衰减计算"/>
<node ID="3a4b9093cc91e29c" TEXT="L3 搜索：pgvector 余弦 0.7+pg_trgm 全文 0.3→Reranker→衰减+过时验证→去重"/>
<node ID="6a50d3d0824ec38c" TEXT="L2 存储：PgMemoryStore 真正独立不依赖 Service；pgvector 向量列+pg_trgm GIN；数据模型加 4 字段"/>
<node ID="f2ffc62e4dd3ba05" TEXT="L1 辅助：Embedding 写入时同步；后台 Agent 提取记忆（互斥最多 5 轮）；24h 门控合并；指数衰减+强化；过时路径验证；索引限 200 行/25KB"/>
</node>
<node ID="a2d7ebc02e9b6f42" TEXT="6. 交互设计：AI 怎么跟人对话协作">
<node ID="6c13409bb9f00ba9" TEXT="Ask 提问增强：一次问多个问题+多选；超时默认决策；三档权限（一次/本次/拒绝）；'其他'自由输入；选项预览"/>
<node ID="ed5f07b4efff808a" TEXT="await 等待增强：TTL 超时保护；心跳保活防清理；多端 resolve-once 取首回复；审批排队；拒绝后终止流程"/>
<node ID="8ef5235b4e3a9ef8" TEXT="display 展示增强：工具开始/完成进度推送；'正在思考'提示；SSE 序号防丢包；失焦桌面通知；多端分层渲染"/>
<node ID="ccdd116ba21e5fcd" TEXT="并发增强：判断操作路径能否并行执行；破坏性操作必须串行；MCP 工具可并行最多 8 个"/>
<node ID="d047946fde41227a" TEXT="子 Agent 委托：隔离上下文、限制工具集、共享迭代预算、SSE 推送子 Agent 开始/完成"/>
</node>
<node ID="c8dbb8991badb2ad" TEXT="7. 计划模式：复杂任务怎么拆解执行">
<node ID="8babf24eb7b2d139" TEXT="自动进入：非 Plan 模式时模型识别复杂任务自动切换；Plan 模式只能调研不能执行"/>
<node ID="884bf97681b79edc" TEXT="人机协作收敛：调研时自然提问，用户随时打字补充想法，多轮来回直到方向收敛"/>
<node ID="f724e73d96ba9eaf" TEXT="todowrite 输出：方收敛后自动输出待办清单，用户审阅确认后点击'开始执行'退出 Plan"/>
<node ID="890a8534731f83cb" TEXT="逐条更新：updateStatus 接口逐条更新进度，Agent 自动标 in_progress/completed，不用每次传完整列表"/>
<node ID="367422d1348e5a30" TEXT="SSE 短路径推送：update→Bus.publish→SSE→Store→Dock，逐条实时推送不等全部完成"/>
<node ID="0e056c846968b2a2" TEXT="Dock 展示：待办在 Dock 不在聊天区；每条可展开看详情；完成后折叠聚焦未完成"/>
<node ID="bb73cdb335456de7" TEXT="区分 AI 规划 vs 技能预设：AI 生成的需审阅确认，技能预设的自动执行无需确认"/>
</node>
<node ID="d66a39b064273e79" TEXT="8. RAG 知识检索：怎么查医学知识更准">
<node ID="edbd3c4c643cbb2d" TEXT="本体 RAG 增强：按医学知识类边界切文档不用固定 token；每段标注类+属性；查询时识别实体类型再搜；用本体约束过滤"/>
<node ID="fb35349d0ea7e668" TEXT="本体约束生成：把医学知识结构注入 Prompt；生成结果用 OWL 校验属性和枚举是否合法"/>
<node ID="873d1f673869e2d5" TEXT="本体 GraphRAG：LLM 抽实体关系构建知识图谱；多跳遍历关系链检索；社区聚类高层概览；SWRL 推理自动补隐含关系"/>
<node ID="3324efd5d272adf4" TEXT="溯源可审计：每个回答断言能追溯到图谱节点/边；验证失败自动重新遍历；溯源信息展示给用户"/>
<node ID="cbe21886a3ce0cce" TEXT="混合排序：图路径深度+社区相关性+向量相似度三路加权合并，权重可配置调优"/>
<node ID="9d05827df9418624" TEXT="技术选型：Milvus/pgvector 向量库+Neo4j/Jena 图数据库+OWL API+Jena Reasoner+医学 Embedding 微调"/>
<node ID="d98a404ae5b19e26" TEXT="分阶段落地：先本体 RAG 基础→图谱构建+实体提取→多跳推理+社区→SWRL 推理闭环+自我演化"/>
</node>
<node ID="507dc250aabcbe12" TEXT="9. 权限设计：安全怎么层层把关">
<node ID="816498fc3f509f62" TEXT="HTTP 认证：JWT 身份认证+Session 防重放+医院 SSO 桥接+限速防暴力破解，四层 Filter 链"/>
<node ID="4fb4c39d84cdef82" TEXT="RBAC 角色：admin/operator/viewer 三角色+项目级隔离（同一用户不同项目不同角色）；@RequireRole 注解+AOP 拦截"/>
<node ID="876efa19bd187ec4" TEXT="工具权限 v2：四层规则来源（项目规则&gt;用户规则&gt;配置规则&gt;会话规则），deny 优先；存 DB+Redis 重启不丢；扩展 db/memory 域"/>
<node ID="41fc7ae66fc30e05" TEXT="命令三级审批：hardline 绝对禁止（rm -rf /等）→dangerous 需人工审批（改 /etc 等）→normal 走策略；管道命令逐段拆分检查"/>
<node ID="53bfc5dc1ca34d89" TEXT="输出安全：50+ 密钥格式自动识别替换为[已隐藏]；防 SSRF（禁内网/云元数据）；路径安全检查（禁 UNC、变量展开）"/>
<node ID="1ae89f75a5dbc2ae" TEXT="数据库 6 张新表：user 改造、role_permission、user_project_role、permission_request、permission_approval、audit_log"/>
<node ID="4afccbeebd577f57" TEXT="五阶段推进：基础认证 RBAC→命令审批+输出安全→持久化+多来源合并→医院 SSO+审计全量→沙箱执行+Auto Classifier"/>
</node>
</node>
</map>