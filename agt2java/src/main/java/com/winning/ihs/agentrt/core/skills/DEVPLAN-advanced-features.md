# SkillMetadata 高级特性开发方案

> 日期：2026-05-28
> 状态：规划（未实施）
> 对应设计文档：`docs/设计方案/技能架构.md` v0.2
> 字段总数：13（原 12 + 新增 system_prompt）

## 现状

5 个 SkillMetadata 字段已解析、Builder 已构建，但**无运行时消费方**：

- `model` / `modelFallback` / `modelCapability` — 声明式，无模型路由
- `requiresMcp` / `requiresSkill` — 声明式，无依赖检查
- `trigger` — SlashSkillRegistry 已消费但**缺单元测试和冲突检测**
- `systemPrompt` — **新增字段，已解析但无消费方**
- `version` — 声明式，暂不做运行时管理（保留字段定义和解析）

## 关键设计决策

### 1. model_hint：两阶段策略

- **Phase 1（本次实施）**：提示性质，注入 `<model_hint>` XML 到 skill_content，LLM 看到但不切换模型
- **Phase 2（未来）**：MainLoopRunner 实际切换模型（mid-turn model switch）
- **降级链**：`model → modelFallback → 当前模型 + 警告`，不阻断执行

### 2. requiresSkill 幂等性：策略 C（依赖声明 + LLM 自行决定）

- 声明是**可选增强提示**，不是准入条件。没声明 = LLM 行为完全不受影响，照常自由调用 skill 工具
- 有声明时只注入依赖提示 XML（几十字节），不自动加载前置技能完整内容：
  ```xml
  <skill_dependency>
    <required name="agentrt-devctl" status="available" description="启停、查端口、看日志" />
  </skill_dependency>
  ```
- LLM 看到声明后自行决定是否调用 `skill("agentrt-devctl")`
- 天然幂等：上下文有则不重调、compact 掉后需要则重调、不需要则跳过
- 无状态追踪、无 token 浪费、无 compact 不可靠问题

### 3. requiresMcp：同理，只注入状态声明，不是准入门槛

- 声明是**可选增强提示**。没声明 = LLM 照常自由调用 MCP 工具，不受任何限制
- 有声明时注入状态提醒：
  ```xml
  <mcp_dependency>
    <required name="chrome-devtools" status="available" />
    <required name="mdt-clinical" status="missing" />
  </mcp_dependency>
  ```
- 不阻断执行，LLM 看到 missing 状态后自行判断能否继续。

### 4. version：暂不做运行时管理

保留字段定义和 SkillFileParser 解析，不做灰度切换或版本冲突处理。同名技能冲突场景极少，需要时再规划。

### 5. 系统提示词注入：三层信息策略

技能元数据在**三个层级**注入 LLM：

**系统提示级 — 静态声明（fmtVerbose）**：在 `<available_skills>` 中扩展每个技能的元数据字段（model/requiresMcp/requiresSkill）。LLM 在决定是否调用某个技能之前就能看到这些信息。只展示声明性数据，不做运行时状态检查（系统提示构建时 MCP 连接状态可能还未就绪）。

**系统提示级 — 技能专属片段（systemPrompt）**：对当前代理可见的技能，若其 `systemPrompt` 字段非空，则将内容注入到系统提示中。这是"始终生效"层，适用于安全约束、格式规范、行为偏好等需要 LLM 每次对话都遵守的指令。与 SkillTool 调用级注入互补：`systemPrompt` 始终存在，`content` 按需注入。

**SkillTool 调用级 — 动态状态**：当 LLM 实际调用 skill 工具时，注入带有实时状态检查的元数据 XML（mcp_dependency 含 available/missing 状态、skill_dependency 含 description）。这是运行时实时检查，确保信息准确。

三层互补：fmtVerbose 给 LLM 全局预览，systemPrompt 给 LLM 始终生效的技能约束，SkillTool 给 LLM 调用时的精确状态。

### 6. InstructionPrompt.java：删除

当前 `InstructionPrompt.java` 是遗留代码 — 有 `build(sessionId)` 方法但**整个代码库无人调用**。其内容（工具使用指南、格式指令、会话上下文）与 `SystemPromptBuilder.buildSystemPrompt()` 中的 `loadInstructionPrompt()`（读取 AGENTS.md/CLAUDE.md）完全不同，功能重叠且已过时。

处理方式：直接删除 `InstructionPrompt.java`，不改造。系统提示词的元数据注入通过扩展 `SkillFmt.fmtVerbose()` 和新增 `systemPrompt` 注入实现，不需要 InstructionPrompt。

## 实施顺序（3 个 Phase）

---

### Phase A：Trigger 注册完善（P0，1~2 天）

**目标**：补齐 SlashSkillRegistry 的 trigger 单元测试 + 冲突检测 + 命令规范化

#### A1. SlashSkillRegistryTest.java（新测试文件）

```
core/skills/SlashSkillRegistryTest.java
```

测试场景：
- `register()` — trigger 为 null → 仅注册 "/" + name
- `register()` — trigger 有值 → 注册 "/" + name + trigger 别名
- `register()` — trigger 不带 "/" 前缀 → 自动加 "/" 前缀
- `register()` — trigger 带 "/" 前缀 → 不重复加 "/"
- `register()` — hidden 技能 → 不注册任何斜杠命令
- `register()` — trigger 冲突 → 后注册者跳过，日志警告
- `resolve()` — 按 name 前缀查找
- `resolve()` — 按 trigger 别名查找
- `isSlashSkill()` — 正确判断

#### A2. SlashSkillRegistry 冲突日志增强

当前冲突处理：`!slashCommands.containsKey(triggerSlash)` → 跳过，无日志。

改为：冲突时记录 `log.warn("Slash command '{}' already registered, skipping trigger alias for skill '{}'", triggerSlash, skill.getName())`。

#### A3. InstructionPrompt.java 删除

当前 `InstructionPrompt.java` 是遗留代码（整个代码库无人调用），删除。

**改动文件**：
- `SlashSkillRegistry.java` — register() 加 log.warn
- 删除 `InstructionPrompt.java`
- 新增 `SlashSkillRegistryTest.java`

**不改**：SlashSkillRegistry 的核心逻辑（先注册优先）不变。

---

### Phase B：SkillTool 元数据注入（P1，2~3 天）

**目标**：SkillTool.execute() 加载技能时，将 model/dependency 信息注入 skill_content XML（提示性质，不切换模型，不自动加载前置技能）

#### B1. SkillFmt.fmtVerbose() 扩展（系统提示级注入）

当前 `fmtVerbose()` 只展示 name/description/location/category/trigger/tags。需要扩展加入 model/requiresMcp/requiresSkill 字段（仅展示声明性数据，不做运行时状态检查）。

扩展后的 `<skill>` 块格式：
```xml
<skill>
  <name>mdt-admission</name>
  <description>MDT 入院审核</description>
  <category>clinical</category>
  <trigger>/mdt</trigger>
  <tags>clinical, mdt</tags>
  <recommended_model>deepseek-v3</recommended_model>
  <model_fallback>qwen-plus</model_fallback>
  <model_capability>long-context, vision</model_capability>
  <requires_mcp>mdt-clinical, chrome-devtools</requires_mcp>
  <requires_skill>agentrt-devctl</requires_skill>
</skill>
```

新增字段**仅在非空时才输出**（避免增加系统提示长度）。无 model/依赖声明的技能输出与当前完全一致，零增量。

改动逻辑：在 `SkillFmt.fmtVerbose()` 第 42 行（tags 输出之后）追加 model/dependency 字段输出。

#### B2. SkillFmtTest 扩展

新增测试场景：
- `fmtVerbose()` — 有 model → 输出 `<recommended_model>`
- `fmtVerbose()` — 无 model → 不输出 model 相关标签
- `fmtVerbose()` — 有 requiresMcp → 输出 `<requires_mcp>`
- `fmtVerbose()` — 无 requiresMcp → 不输出 dependency 标签
- `fmtVerbose()` — 有 requiresSkill → 输出 `<requires_skill>`
- `fmtVerbose()` — 全部元数据非空 → 完整输出
- `fmtVerbose()` — 全部元数据为默认值 → 输出与当前完全一致（零增量）

#### B3. SkillMetadataInjector.java（新工具类）

```
core/skills/SkillMetadataInjector.java
```

职责：从 SkillMetadata 生成 XML 片段，用于 SkillTool 调用级注入（带实时状态检查）。

方法签名：
```java
public final class SkillMetadataInjector {

    /** 生成模型提示 XML 片段 — 提示性质，不切换模型 */
    public static String modelHint(SkillMetadata meta) {
        // 无 model 字段 → 返回空字符串
        // 有 model → 返回：
        // <model_hint recommended="deepseek-v3" fallback="qwen-plus">
        //   capability: long-context, vision
        // </model_hint>
    }

    /** 生成 MCP 依赖声明 XML 片段 — 含实时状态检查 */
    public static String mcpDeclaration(SkillMetadata meta, Set<String> connectedMcpNames) {
        // requiresMcp 为空 → 返回空字符串
        // 有依赖 → 逐个检查 connectedMcpNames 是否包含 → 返回：
        // <mcp_dependency>
        //   <required name="chrome-devtools" status="available" />
        //   <required name="mdt-clinical" status="missing" />
        // </mcp_dependency>
    }

    /** 生成前置技能依赖声明 XML 片段 — 策略C：含实时状态 + description */
    public static String skillDeclaration(SkillMetadata meta, Set<String> availableSkillNames) {
        // requiresSkill 为空 → 返回空字符串
        // 有依赖 → 逐个检查 availableSkillNames 是否包含 → 返回：
        // <skill_dependency>
        //   <required name="agentrt-devctl" status="available" description="启停、查端口" />
        //   <required name="agentrt-verify" status="missing" description="改代码后验收" />
        // </skill_dependency>
    }

    /** 生成完整元数据摘要（model_hint + mcp_dependency + skill_dependency） */
    public static String metadataSummary(SkillInfo info, Set<String> connectedMcpNames, Set<String> availableSkillNames) {
        // 拼接上述三个片段，各片段为空时跳过
    }
}
```

#### B4. SkillTool.execute() 改造

在 `SkillTool.java` 的 `execute()` 方法中，skill_content 关闭标签前追加元数据摘要：

```java
// 当前第 136 行：content.append("</skill_content>");
// 改为：

// 元数据注入（提示性质：model_hint + 依赖声明）
Set<String> connectedMcpNames = getConnectedMcpNames();
Set<String> availableSkillNames = getAvailableSkillNames();
String metaSummary = SkillMetadataInjector.metadataSummary(info, connectedMcpNames, availableSkillNames);
if (!metaSummary.isEmpty()) {
    content.append("\n").append(metaSummary);
}
content.append("</skill_content>");
```

辅助方法：
```java
private static Set<String> getConnectedMcpNames() {
    // 从 McpClientService.INSTANCE.listClients() 提取所有 name
    // 过滤 status=="connected"
    // McpClientService 为 null → 返回空 Set
}

private static Set<String> getAvailableSkillNames() {
    // 从 SkillService.INSTANCE.listSkills() 提取所有 name
    // SkillService 为 null → 返回空 Set
}
```

#### B5. SkillMetadataInjectorTest.java（新测试文件）

```
core/skills/SkillMetadataInjectorTest.java
```

测试场景：
- `modelHint()` — 无 model → 空字符串
- `modelHint()` — 有 model 无 fallback → 单行提示
- `modelHint()` — 有 model + fallback + capability → 完整 XML
- `mcpDeclaration()` — 无 requiresMcp → 空字符串
- `mcpDeclaration()` — 有依赖且全可用 → 全 available
- `mcpDeclaration()` — 有依赖且部分缺失 → mixed status
- `skillDeclaration()` — 无 requiresSkill → 空字符串
- `skillDeclaration()` — 有依赖且全可用 → 全 available
- `skillDeclaration()` — 有依赖且部分缺失 → mixed status
- `skillDeclaration()` — 缺失技能附带 description
- `metadataSummary()` — 综合拼装验证（model + mcp + skill）
- `metadataSummary()` — 全部为空 → 空字符串
- XML 特殊字符转义（model 名称含特殊字符）

**改动文件**：
- 修改 `SkillFmt.java` — fmtVerbose() 扩展元数据字段输出
- 修改 `SkillFmtTest.java` — 新增元数据字段测试场景
- 新增 `SkillMetadataInjector.java`
- 新增 `SkillMetadataInjectorTest.java`
- 修改 `SkillTool.java` — execute() 方法追加元数据

**不改**：MainLoopRunner、ChatClient 配置、模型实际切换逻辑（Phase 2 内容）

---

### Phase C：SkillDependencyChecker（P1，2~3 天）

**目标**：将 Phase B 的依赖检查逻辑从 SkillTool 内联提升为独立服务，支持 MCP 状态检查 + 技能可用性检查，仍采用策略 C（声明注入，不自动加载）

#### C1. SkillDependencyChecker.java（新服务类）

```
core/skills/SkillDependencyChecker.java
```

职责：技能依赖状态检查（不做自动加载，只返回检查结果供 SkillMetadataInjector 生成声明 XML）。

方法签名：
```java
@Component
public class SkillDependencyChecker {

    public static volatile SkillDependencyChecker INSTANCE;

    /** 检查 MCP 依赖 — 返回每个依赖的可用状态 */
    public List<DependencyStatus> checkMcpDependencies(SkillInfo skill) {
        // requiresMcp → 逐个检查 McpClientService.INSTANCE.listClients()
        // 仅 status=="connected" 的客户端视为可用
        // 返回 DependencyStatus(name, status, description)
    }

    /** 检查前置技能依赖 — 返回每个依赖的可用状态 + description */
    public List<DependencyStatus> checkSkillDependencies(SkillInfo skill) {
        // requiresSkill → 逐个检查 SkillService.INSTANCE.getSkill()
        // 已找到 → status=available, description=skill.getDescription()
        // 未找到 → status=missing, description=null
    }

    /** 综合检查 — 返回 DependencyCheckResult */
    public DependencyCheckResult checkAll(SkillInfo skill) {
        // 调用 checkMcpDependencies + checkSkillDependencies
        // 返回 DependencyCheckResult
    }
}
```

#### C2. DependencyStatus.java（新数据类）

```java
public final class DependencyStatus {
    private final String name;        // 依赖名称（MCP 服务名或技能名）
    private final String status;      // "available" 或 "missing"
    private final String description; // 可用时为技能描述，不可用时为 null

    // 构造后不可变
}
```

#### C3. DependencyCheckResult.java（新数据类）

```java
public final class DependencyCheckResult {
    private final List<DependencyStatus> mcpStatuses;     // MCP 依赖状态列表
    private final List<DependencyStatus> skillStatuses;   // 前置技能依赖状态列表
    private final String modelHint;                       // 模型提示 XML（复用 SkillMetadataInjector.modelHint）

    // Builder 模式，构造后不可变
}
```

#### C4. SkillTool.execute() 改造

将 Phase B 的内联检查替换为 SkillDependencyChecker：

```java
// 替换 Phase B 的 getConnectedMcpNames()/getAvailableSkillNames() 内联逻辑
DependencyCheckResult result = SkillDependencyChecker.INSTANCE.checkAll(info);
String metaXml = SkillMetadataInjector.fromCheckResult(result);
```

SkillMetadataInjector 新增方法：
```java
/** 从 DependencyCheckResult 生成完整元数据 XML */
public static String fromCheckResult(DependencyCheckResult result) {
    // 调用 modelHint() + mcpDeclarationFromStatuses() + skillDeclarationFromStatuses()
}
```

#### C5. SkillDependencyCheckerTest.java（新测试文件）

测试场景：
- `checkMcpDependencies()` — 无 requiresMcp → 空列表
- `checkMcpDependencies()` — 全可用 → 全 available
- `checkMcpDependencies()` — 部分缺失 → mixed
- `checkMcpDependencies()` — McpClientService 为 null → 全 missing
- `checkSkillDependencies()` — 无 requiresSkill → 空列表
- `checkSkillDependencies()` — 全可用 → 全 available + description
- `checkSkillDependencies()` — 部分缺失 → mixed
- `checkSkillDependencies()` — SkillService 为 null → 全 missing
- `checkAll()` — 综合检查

#### C6. DependencyCheckResultTest.java + DependencyStatusTest.java

- Builder 构建 + 不可变验证

**改动文件**：
- 新增 `SkillDependencyChecker.java`
- 新增 `DependencyStatus.java`
- 新增 `DependencyCheckResult.java`
- 新增 `SkillDependencyCheckerTest.java`
- 新增 `DependencyCheckResultTest.java`
- 新增 `DependencyStatusTest.java`
- 修改 `SkillMetadataInjector.java` — 新增 fromCheckResult() 方法
- 修改 `SkillMetadataInjectorTest.java` — 新增 fromCheckResult 测试
- 修改 `SkillTool.java` — 替换内联检查为 SkillDependencyChecker 调用

---

### Phase D：system_prompt 系统提示注入（P1，1~2 天）

**目标**：将技能的 `systemPrompt` 字段内容注入到 LLM 系统提示中，实现"始终生效"的技能专属指令层

#### D1. SkillMetadata.java 新增 systemPrompt 字段

当前 SkillMetadata 有 12 个字段，新增第 13 个：

```java
// 技能专属系统提示片段。非空时注入到 LLM 系统提示中（始终生效层）。
// 与 content（按需注入）互补：systemPrompt 始终存在，content 仅 SkillTool 调用时注入。
// 默认 null → 不注入任何技能专属片段
private final String systemPrompt;
```

Builder 内：
```java
private String systemPrompt = null;  // 默认 null → 不注入
public Builder systemPrompt(String systemPrompt) { this.systemPrompt = systemPrompt; return this; }
```

Getter：
```java
public String getSystemPrompt() { return systemPrompt; }
```

toString 内追加 `", systemPrompt=" + systemPrompt`。

#### D2. SkillFileParser.java 解析 system_prompt

在 `parseMetadata()` 方法中追加解析：

metadata 内优先时：
```java
builder.systemPrompt(getString(metaMap, "system_prompt"));
```

降级兼容时（无 metadata 键）不读取 system_prompt（顶层无此字段）。

#### D3. SystemPromptBuilder.java 注入 systemPrompt

当前 SystemPromptBuilder.buildSystemPrompt() 在第 58~67 行注入 `<available_skills>`。
需要在其之后追加 systemPrompt 注入逻辑：

```java
// 注入可见技能的 systemPrompt 片段（始终生效层）
if (SkillService.INSTANCE != null) {
    String agentName = template.getAgentName();
    List<SkillInfo> filtered = SkillFmt.filterByAgent(skills, agentName);
    List<String> systemPrompts = filtered.stream()
            .map(SkillInfo::getSystemPrompt)
            .filter(sp -> sp != null && !sp.isBlank())
            .collect(Collectors.toList());
    if (!systemPrompts.isEmpty()) {
        sb.append("\n\n<skill_system_prompts>\n");
        for (String sp : systemPrompts) {
            sb.append(sp).append("\n");
        }
        sb.append("</skill_system_prompts>");
    }
}
```

输出格式示例：
```xml
<skill_system_prompts>
临床报告安全约束：
1. 所有诊断建议必须注明依据来源
2. 涉及患者隐私信息时提醒脱敏处理
3. 不得在报告中猜测未经检查确认的症状

始终使用 JSON 格式输出临床数据
</skill_system_prompts>
```

#### D4. SkillMetadataTest 新增测试场景

- `systemPrompt` 默认值为 null
- Builder 构建含 systemPrompt 的 SkillMetadata
- getSystemPrompt() 返回正确值
- 不可变验证（构建后不可修改）

#### D5. SkillFileParserV2Test 新增测试场景

- metadata 内有 system_prompt → 解析为 SkillMetadata.systemPrompt
- metadata 内无 system_prompt → systemPrompt 为 null
- system_prompt 为多行 YAML 块字符串 → 正确解析
- 顶层无 metadata → systemPrompt 为 null（不降级读取）

#### D6. SystemPromptBuilderTest 或集成验证

验证场景：
- 所有可见技能无 systemPrompt → 系统提示不含 `<skill_system_prompts>` 标签
- 1 个技能有 systemPrompt → 注入该片段
- 多个技能有 systemPrompt → 拼接所有片段
- hidden 技能的 systemPrompt → 不注入（filterByAgent 已过滤）

**改动文件**：
- 修改 `SkillMetadata.java` — 新增 systemPrompt 字段 + Builder + Getter + toString
- 修改 `SkillFileParser.java`（或 SkillFileParserV2）— parseMetadata() 追加 system_prompt 解析
- 修改 `SystemPromptBuilder.java` — buildSystemPrompt() 追加 systemPrompt 注入
- 修改 `SkillMetadataTest` — 新增 systemPrompt 测试
- 修改 `SkillFileParserV2Test` — 新增 system_prompt 解析测试

**不改**：SkillTool.java（systemPrompt 不在 SkillTool 调用级注入）、SkillFmt.java（fmtVerbose 不输出 systemPrompt 内容，避免系统提示过长）

---

## 新增文件汇总

| Phase | 源文件 | 测试文件 |
|-------|--------|----------|
| A | — | SlashSkillRegistryTest.java |
| B | SkillMetadataInjector.java | SkillMetadataInjectorTest.java |
| C | SkillDependencyChecker.java, DependencyStatus.java, DependencyCheckResult.java | SkillDependencyCheckerTest.java, DependencyCheckResultTest.java, DependencyStatusTest.java |
| D | — | SkillMetadataTest 扩展、SkillFileParserV2Test 扩展 |

## 修改文件汇总

| Phase | 文件 | 改动 |
|-------|------|------|
| A | SlashSkillRegistry.java | register() 加冲突 log.warn |
| A | 删除 InstructionPrompt.java | 遗留代码清理 |
| B | SkillFmt.java | fmtVerbose() 扩展元数据字段输出 |
| B | SkillFmtTest.java | 新增元数据字段测试场景 |
| B | SkillTool.java | execute() 追加元数据摘要 |
| C | SkillMetadataInjector.java | 新增 fromCheckResult() |
| C | SkillTool.java | 替换内联检查为 SkillDependencyChecker |
| D | SkillMetadata.java | 新增 systemPrompt 字段 |
| D | SkillFileParser.java（或 SkillFileParserV2） | parseMetadata() 追加 system_prompt |
| D | SystemPromptBuilder.java | buildSystemPrompt() 追加 systemPrompt 注入 |

## 不改的内容

- `SkillInfo.java` — 结构不变（SkillMetadata 内新增字段自动可通过 metadata.getSystemPrompt() 访问）
- `MainLoopRunner.java` — 模型实际切换（Phase 2）不在本方案范围
- `ChatClient` 配置 — 不涉及模型切换
- 删除 `InstructionPrompt.java` — 遗留代码，无人调用
- `version` 字段 — 保留定义和解析，暂不做运行时管理
- `SkillFmt.java` — fmtVerbose() 不输出 systemPrompt 内容（避免系统提示过长）
- `SkillTool.java` — SkillTool 调用级不注入 systemPrompt（它是"始终生效"层，不在按需层重复）

## 验证方案

每个 Phase 完成后：
1. 运行对应测试：`cd agt2java && mvn test -Dtest=<TestClass>`
2. 运行全量测试：`cd agt2java && mvn test`
3. 启动应用，用 skill 工具加载含 metadata 的技能，检查 skill_content 输出是否包含元数据片段