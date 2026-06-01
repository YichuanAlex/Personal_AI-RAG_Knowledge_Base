# 数字空间 Git 化存储实施 PRD

## 1. 背景

数字空间采用 Git 目录型存储，不通过数据库维护文件树，不再按会话文件、输出文件、临时文件、风险文件等业务分区。

本次进入真实实现阶段，范围包括：

- 应用智能体保存 / 发布后的 Git 同步逻辑。
- 公共资源保存 / 发布后的 Git 同步逻辑。
- 数字分身保存 / 发布后的 Git 同步逻辑。
- agentrt 从 Git 拉取文件和配置时的目录约定。
- 服务器本地 checkout 副本的目录约定。

## 2. 总体原则

- 文件树以 Git 仓库为准，平台不建文件树数据库。
- 项目采用三类 Git 仓库隔离：`system-repo`、`agents-repo`、`user-{userId}-repo`。
- `system-repo` 仓库根目录直接存放公共 system 资源，不再额外套一层 `system/`。
- `agents-repo` 仓库根目录直接按 agent 维度划分，不再额外套一层 `agents/`。
- 每个用户一个独立 Git 仓库，仓库名示例为 `user-{userId}-repo`。
- `.agent/` 是隐藏配置区，文件管理页面不展示、不允许用户操作。
- agent 的 `.agent/` 目录只存当前 agent 主配置文件 `xxx.md`。
- 普通文件直接放在 agent 目录或分身目录根下，不强制增加 `files/` 层。
- 保存 / 发布动作都通过统一 Git 同步服务写入对应仓库。

## 3. 仓库划分

经过讨论，确定采用三类 Git 仓库管理项目，以避免 system、agents、users 相互影响。

### 3.1 System 仓库

`system-repo` 用于存放公共的 system 资源。

```text
system-repo.git
  tools/
    {toolId}/
      manifest.md
      schema.md
      versions/
        {versionId}.md

  mcp/
    {mcpId}/
      manifest.md
      connection.md
      tools.md
      versions/
        {versionId}.md

  skills/
    {skillId}/
      manifest.md
      package/
      versions/
        {versionId}.md

  knowledge/
    {knowledgeId}/
      manifest.md
      documents/
      index.md
      versions/
        {versionId}.md

  a2ui/
    {templateId}/
      manifest.md
      schema.md
      preview.md
      versions/
        {versionId}.md
```

说明：

- `tools/`、`mcp/`、`skills/`、`knowledge/`、`a2ui/` 是平台公共 system 资源目录。
- `system-repo` 不存某个具体 agent 的私有配置和普通文件。
- `system-repo` 不存用户资源、不存数字分身文件。

### 3.2 Agents 仓库

`agents-repo` 用于存放应用智能体空间。每个 agent 在仓库根目录下独立一个目录。

```text
agents-repo.git
  {agentId}/
    .agent/
      xxx.md

    file1.md
    file2.pdf
    file3.docx
    业务资料/

  {agentId2}/
    .agent/
      xxx.md

    file1.md
```

说明：

- `{agentId}/` 是某一个应用智能体的独立目录。
- `{agentId}/.agent/xxx.md` 是当前 agent 的主配置文件。
- `.agent/` 下不再拆分 `manifest.md`、`prompt.md`、`tools.md`、`mcp.md`、`skills.md` 等多个文件。
- 普通文件直接放在 `{agentId}/` 下。
- 现有逻辑中生成在 agent 根目录的 `xxx.md` 配置文件，需要迁移到 `{agentId}/.agent/xxx.md`。
- `agents-repo` 不存 system 公共资源、不存用户资源、不存数字分身文件。

### 3.3 Users 仓库

用户仓库按用户维度拆分，每个用户一个独立 Git 仓库，示例为 `user-{userId}-repo`。

用户仓库根目录包含两类内容：

- 用户个人资源：用户上传或创建的 mcp、skill、tool、知识库、a2ui 等资源。
- 分身文件夹：每个数字分身一个独立目录，目录下包含该分身的 `.agent/` 和用户上传的分身资源。

```text
user-{userId}-repo.git
  skills/
    {skillId}/
      manifest.md
      package/
      versions/
        {versionId}.md

  tools/
    {toolId}/

  mcp/
    {mcpId}/

  knowledge/
    {knowledgeId}/

  a2ui/
    {templateId}/

  {avatarDir}/
    .agent/
      xxx.md

    file1.md
    file2.pdf
    file3.png
    病例资料/
    宣教材料/

  {avatarDir2}/
    .agent/
      xxx.md

    file1.md
```

说明：

- 用户个人资源直接放在用户仓库根目录下的资源目录中，例如 `skills/{skillId}/`。
- 用户个人资源不放进某个分身目录，可被该用户下多个分身引用。
- 每个分身都是独立空间；分身配置放在 `{avatarDir}/.agent/`，分身上传资源放在 `{avatarDir}/` 下。
- 同一个用户的多个分身在同一个用户仓库中，但文件空间彼此隔离。
- 一个用户一个 Git 仓库，不再把所有用户放到一个统一的 `users-repo` 下。

### 3.4 仓库边界

- `system-repo`：只放公共 system 资源。
- `agents-repo`：只放应用智能体目录，包括 agent 主配置和普通文件。
- `user-{userId}-repo`：只放该用户资产，包括个人资源和该用户下所有分身目录。
- 三类仓库相互独立，保存 / 发布 / 文件管理互不写入对方仓库。

## 4. Git 仓库存储结构与服务器文件存储结构

本章明确区分两类路径：

- Git 仓库存储结构：远端仓库内部的业务目录结构。
- 服务器文件存储结构：服务器本地保存 Git checkout 副本的磁盘目录结构。

### 4.1 Git 仓库存储结构示例

以下路径都是 Git 仓库内部路径，不包含服务器运行目录，例如 `.run/`、`/data/`、`repos/`。

```text
system-repo.git
  tools/
  mcp/
  skills/
  knowledge/
  a2ui/

agents-repo.git
  agent_mdt/
    .agent/
      agent_mdt.md
    知识资料/
    病例模板/

  agent_followup/
    .agent/
      agent_followup.md
    随访模板/
    宣教资料/

user-zhangsan-repo.git
  skills/
    user_uploaded_skill_001/
      manifest.md
      package/
  tools/
  mcp/
  knowledge/
  a2ui/

  fensh1/
    .agent/
      fensh1.md
    病例资料/
    宣教材料/
    个人知识.md

  fensh2/
    .agent/
      fensh2.md
    学习资料/

user-lisi-repo.git
  skills/
  tools/
  mcp/
  knowledge/
  a2ui/

  nutrition/
    .agent/
      nutrition.md
    营养宣教/
```

### 4.2 服务器文件存储结构示例

服务器只保存各 Git 仓库的 checkout 副本。服务器目录是工作副本容器，不是 Git 仓库内部业务路径。

开发环境示例：

```text
/Users/lijiajia/Desktop/agentCC-cc2rt/.run/avatar-spaces/repos/
  system/             # system-repo checkout
  agents/             # agents-repo checkout
  users/
    zhangsan/         # user-zhangsan-repo checkout
    lisi/             # user-lisi-repo checkout
```

部署环境示例：

```text
/data/agentcc/avatar-spaces/repos/
  system/             # system-repo checkout
  agents/             # agents-repo checkout
  users/
    {userId}/         # user-{userId}-repo checkout
```

开发环境完整展开示例：

```text
/Users/lijiajia/Desktop/agentCC-cc2rt/.run/avatar-spaces/repos/
  system/
    .git/
    tools/
    mcp/
    skills/
    knowledge/
    a2ui/
    agents/

  agents/
    .git/
    agent_mdt/
      .agent/
        agent_mdt.md
      知识资料/
      病例模板/
    agent_followup/
      .agent/
        agent_followup.md
      随访模板/
      宣教资料/

  users/
    zhangsan/
      .git/
      skills/
      tools/
      mcp/
      knowledge/
      a2ui/
      fensh1/
        .agent/
          fensh1.md
        病例资料/
        宣教材料/
      fensh2/
        .agent/
          fensh2.md
        学习资料/

    lisi/
      .git/
      skills/
      tools/
      mcp/
      knowledge/
      a2ui/
      nutrition/
        .agent/
          nutrition.md
        营养宣教/
```

说明：

- 本地根目录通过配置项指定，例如 `AVATAR_SPACE_REPO_ROOT`。
- `repos/system/` 是 `system-repo` 的 checkout 副本。
- `repos/agents/` 是 `agents-repo` 的 checkout 副本。
- `repos/users/{userId}/` 是 `user-{userId}-repo` 的 checkout 副本。
- `.git/` 是 Git checkout 后的本地元数据目录，不属于业务路径，文件管理接口不得展示或操作。
- 不要每次文件操作都重新 clone，优先复用本地工作副本并 pull 最新。

## 5. `.agent` 目录规则

`.agent` 是系统隐藏目录，不是用户文件区。

前端文件管理默认：

- 不展示 `.agent`。
- 不允许上传到 `.agent`。
- 不允许重命名、移动、删除 `.agent`。
- 文件占用统计排除 `.agent`。

运行时规则：

- agentrt 读取应用智能体时，从 `agents-repo/{agentId}/` 读取普通文件，从 `agents-repo/{agentId}/.agent/xxx.md` 读取当前 agent 主配置。
- agentrt 读取数字分身时，从 `user-{userId}-repo/{avatarDir}/` 读取分身普通文件，从 `user-{userId}-repo/{avatarDir}/.agent/xxx.md` 读取当前分身配置。
- agentrt 可按配置从 `user-{userId}-repo/skills/`、`mcp/`、`tools/`、`knowledge/`、`a2ui/` 引用该用户个人资源。
- agentrt 可按配置从 `system-repo/` 引用平台公共资源。

## 6. 场景化存储结构

本章节用于审核不同业务场景下到底写入哪个 Git 仓库、仓库内目录长什么样。

### 6.1 公共资源：Tool 保存 / 发布

写入仓库：`system-repo`

```text
system-repo.git
  tools/
    {toolId}/
      manifest.md
      schema.md
      versions/
        {versionId}.md
```

说明：

- 保存 tool 时更新 `tools/{toolId}/manifest.md` 和必要配置文件。
- 发布 tool 时写入或更新 `tools/{toolId}/versions/{versionId}.md`。
- 不写入 `agents-repo`。
- 不写入任何用户仓库。

### 6.2 公共资源：MCP 保存 / 发布

写入仓库：`system-repo`

```text
system-repo.git
  mcp/
    {mcpId}/
      manifest.md
      connection.md
      tools.md
      versions/
        {versionId}.md
```

说明：

- 保存 MCP 时更新当前 MCP 配置。
- 发布 MCP 时写入发布版本快照。
- MCP 同步出的工具清单可以写入 `tools.md`，但仍归属 `system-repo`。

### 6.3 公共资源：Skill 保存 / 发布

写入仓库：`system-repo`

```text
system-repo.git
  skills/
    {skillId}/
      manifest.md
      package/
      versions/
        {versionId}.md
```

说明：

- 保存 skill 时同步技能元数据和技能包。
- 发布 skill 时写入发布版本快照。
- agent 或分身只在自己的 `.agent/xxx.md` 中记录绑定关系，不复制公共 skill 到私有目录。

### 6.4 公共资源：知识库保存 / 发布

写入仓库：`system-repo`

```text
system-repo.git
  knowledge/
    {knowledgeId}/
      manifest.md
      documents/
        file1.md
        file2.pdf
      index.md
      versions/
        {versionId}.md
```

说明：

- 知识库公共配置和公共文档进入 `system-repo/knowledge/`。
- 向量索引、切片结果是否进入 Git 由后续实现决定；本 PRD 先要求保存可复现的配置和源文档描述。

### 6.5 公共资源：A2UI 保存 / 发布

写入仓库：`system-repo`

```text
system-repo.git
  a2ui/
    {templateId}/
      manifest.md
      schema.md
      preview.md
      versions/
        {versionId}.md
```

说明：

- 保存 A2UI 时更新模板定义。
- 发布 A2UI 时写入发布版本快照。

### 6.6 应用智能体：新建 / 保存草稿

写入仓库：`agents-repo`

```text
agents-repo.git
  {agentId}/
    .agent/
      xxx.md

    file1.md
    file2.pdf
    业务资料/
```

说明：

- 新建 agent 时在 `agents-repo/{agentId}/` 下创建独立目录。
- 保存草稿只更新 `{agentId}/.agent/xxx.md`。
- 当前 agent 目录下普通文件不因保存草稿被删除或覆盖。
- 旧逻辑中的根目录 `xxx.md` 配置文件应迁移到 `{agentId}/.agent/xxx.md`。

### 6.7 应用智能体：发布

写入仓库：`agents-repo`

```text
agents-repo.git
  {agentId}/
    .agent/
      xxx.md

    file1.md
    file2.pdf
```

说明：

- 发布时更新 `{agentId}/.agent/xxx.md`。
- 发布动作不覆盖当前 agent 目录下的普通文件。
- agentrt 使用发布版本时，从 `{agentId}/.agent/xxx.md` 读取配置，从 `{agentId}/` 读取普通文件。

### 6.8 应用智能体：数字空间文件管理

写入仓库：`agents-repo`

```text
agents-repo.git
  {agentId}/
    .agent/        # 页面隐藏
    file1.md
    file2.pdf
    file3.docx
    业务资料/
```

页面展示：

```text
file1.md
file2.pdf
file3.docx
业务资料/
```

说明：

- 上传、新建文件夹、重命名、移动、删除只作用于 `{agentId}/` 下的普通文件。
- 文件管理页面不能写入 `.agent`。

### 6.9 用户个人资源：保存 / 发布

写入仓库：`user-{userId}-repo`

```text
user-{userId}-repo.git
  skills/
    {skillId}/
      manifest.md
      package/
      versions/
        {versionId}.md
  tools/
    {toolId}/
  mcp/
    {mcpId}/
  knowledge/
    {knowledgeId}/
  a2ui/
    {templateId}/
```

说明：

- 用户自己上传或创建的 skill、tool、mcp、知识库、a2ui 等资源，放在用户仓库根目录下的对应资源目录。
- 这些资源不是某一个分身的私有文件，可被该用户下多个分身在配置中引用。
- 用户个人资源的保存 / 发布由各自资源管理页面触发，不通过某个分身文件空间写入。
- 分身绑定这些资源时，只在当前分身 `.agent/xxx.md` 中记录引用关系，不把资源包复制到分身目录。

### 6.10 数字分身：数字空间文件管理

写入仓库：`user-{userId}-repo`

```text
user-{userId}-repo.git
  skills/        # 用户个人资源，不属于当前分身文件区
  tools/
  mcp/

  {avatarDir}/
    .agent/      # 页面隐藏
    file1.md
    file2.pdf
    file3.png
    病例资料/
    宣教材料/
```

页面进入当前分身后，只展示 `{avatarDir}/` 下的普通文件：

```text
file1.md
file2.pdf
file3.png
病例资料/
宣教材料/
```

说明：

- 数字分身的上传、新建文件夹、重命名、移动、删除，只作用于当前 `{avatarDir}/`。
- `{avatarDir}/.agent` 不展示、不允许普通文件操作。
- 用户不能通过某个分身空间跳出到用户仓库根目录，也不能操作其他分身目录。
- 用户仓库根目录下的 `skills/`、`tools/`、`mcp/` 等个人资源不作为该分身文件列表展示。

### 6.11 数字分身：新建 / 保存草稿

写入仓库：`user-{userId}-repo`

```text
user-{userId}-repo.git
  {avatarDir}/
    .agent/
      xxx.md

    file1.md
    file2.pdf
    病例资料/
```

说明：

- 新建分身时，在当前用户仓库下创建独立 `{avatarDir}/`。
- 保存分身草稿只更新 `{avatarDir}/.agent/xxx.md`。
- 当前分身目录下的普通文件不因保存分身被删除或覆盖。
- 旧逻辑中散落在用户仓库根目录的分身配置文件，需要迁移到对应 `{avatarDir}/.agent/xxx.md`。

### 6.12 数字分身：发布

写入仓库：`user-{userId}-repo`

```text
user-{userId}-repo.git
  {avatarDir}/
    .agent/
      xxx.md

    file1.md
    file2.pdf
```

说明：

- 发布分身时更新当前分身 `{avatarDir}/.agent/xxx.md`。
- 发布动作不覆盖当前分身目录下的普通文件。
- agentrt 运行该分身时，从 `{avatarDir}/.agent/xxx.md` 读取配置，从 `{avatarDir}/` 读取当前分身普通文件，并可按配置引用用户仓库根目录下的个人资源。

### 6.13 agentrt 拉取运行

agentrt 按运行对象拉取对应仓库。

运行应用智能体：

```text
agents-repo.git
  {agentId}/
    .agent/
      xxx.md       # agentrt 读取当前 agent 主配置
    file1.md       # agentrt 可读取普通文件
```

运行数字分身：

```text
user-{userId}-repo.git
  skills/          # 用户个人资源，可被当前分身按配置引用
  tools/
  mcp/

  {avatarDir}/
    .agent/
      xxx.md       # agentrt 读取当前分身配置
    file1.md       # agentrt 可读取当前分身普通文件
    病例资料/
```

读取公共资源：

```text
system-repo.git
  tools/
  mcp/
  skills/
  knowledge/
  a2ui/
```

说明：

- agentrt 不依赖前端文件树数据库。
- agentrt 读取 `.agent/xxx.md` 作为配置来源。
- 运行 agent 时，agentrt 读取 `agents-repo/{agentId}/` 下普通文件作为对象可用资源。
- 运行分身时，agentrt 读取当前分身目录普通文件作为分身私有资源，同时可读取用户仓库根目录下被配置引用的个人资源。

## 7. 「数字空间」功能实现

### 7.1 页面入口

「数字空间」页面展示两类空间：

- 应用智能体空间：对应 `agents-repo/{agentId}/` 下的某一个 agent 目录。
- 数字分身空间：对应 `user-{userId}-repo/{avatarDir}/` 下的某一个分身目录。

系统公共资源不作为普通用户的数字空间入口，公共资源由 tool、mcp、skill、知识库、a2ui 等各自管理页面发布 / 保存后同步到 `system-repo`。

用户个人资源也不作为某个分身文件空间直接展示；用户上传或创建的 skill、tool、mcp、知识库、a2ui 等资源，由对应资源管理页面写入当前用户仓库根目录。

### 7.2 文件管理范围

选择应用智能体时：

```text
agents-repo/{agentId}/
```

页面展示当前 agent 目录下除 `.agent`、`.git`、`.gitkeep` 以外的普通文件和文件夹。

选择数字分身时：

```text
user-{userId}-repo/{avatarDir}/
```

页面展示当前分身目录下除 `.agent`、`.git`、`.gitkeep` 以外的普通文件和文件夹。

页面不能跳到用户仓库根目录，也不能展示或操作其他分身目录。

### 7.3 文件管理能力

第一版需要支持：

- 查看应用智能体和数字分身列表。
- 按对象类型筛选。
- 关键字搜索对象名称和仓库路径。
- 查看当前对象文件根目录的普通文件树。
- 上传文件。
- 新建文件夹。
- 重命名。
- 移动。
- 删除。
- 下载。
- 查看文件详情。

不需要：

- 新建 Markdown 专用按钮。
- 会话上传 / 会话产出 / 风险文件分区。
- 配置资产、权限审计、策略配额 Tab。
- 在文件管理页面展示 `.agent`。

### 7.4 文件占用统计

文件占用由后端基于本地检出的 Git 工作区统计。

统计口径：

- agent 空间：统计 `agents-repo/{agentId}/` 下普通文件。
- 数字分身空间：统计 `user-{userId}-repo/{avatarDir}/` 下普通文件。
- 排除 `.git`、`.agent`、`.gitkeep` 等内部文件。
- 不展示 Git pack/object 压缩后的物理占用。

## 8. 应用智能体保存 / 发布同步逻辑

### 8.1 仓库目标

每个 agent 在 `agents-repo` 仓库根目录下独立一个目录。

```text
agents-repo.git
  {agentId}/
```

### 8.2 保存同步

保存 agent 时：

- 平台保存数据库中的 agent 草稿配置。
- 将当前 agent 配置序列化为 `{agentId}/.agent/xxx.md`。
- 若 `agents-repo` 不存在本地副本，先 clone 或初始化本地副本。
- 写入 `{agentId}/.agent/xxx.md` 后执行 git commit。
- 如开启远端同步，执行 git push。

### 8.3 发布同步

发布 agent 时：

- 将发布版本配置写入 `agents-repo/{agentId}/.agent/xxx.md`。
- 普通文件不被发布动作覆盖。
- commit message 需要体现 agent、版本号、发布动作。
- 发布成功后，agentrt 可拉取 `agents-repo` 并进入 `{agentId}/` 运行。

### 8.4 旧逻辑调整

现有逻辑中若存在根目录 `xxx.md` 作为 agent 配置输出：

```text
agents-repo.git
  {agentId}/
    xxx.md
```

调整为：

```text
agents-repo.git
  {agentId}/
    .agent/
      xxx.md
```

当前 agent 目录只保留普通资源文件。

## 9. 公共资源保存 / 发布同步逻辑

### 9.1 仓库目标

使用 `system-repo` 作为平台公共资源仓库，公共资源直接写在仓库根目录下对应资源目录。

```text
system-repo.git
  tools/
  mcp/
  skills/
  knowledge/
  a2ui/
```

### 9.2 同步对象

以下资源保存 / 发布时同步到 `system-repo`：

- tool
- mcp
- skill
- 知识库
- a2ui

### 9.3 路径建议

```text
tools/{toolId}/manifest.md
mcp/{mcpId}/manifest.md
skills/{skillId}/manifest.md
knowledge/{knowledgeId}/manifest.md
a2ui/{templateId}/manifest.md
```

如果资源有多文件包，可在对应资源目录下继续展开：

```text
skills/{skillId}/
  manifest.md
  package/

knowledge/{knowledgeId}/
  manifest.md
  documents/
```

### 9.4 保存 / 发布规则

- 保存：同步当前资源草稿或当前配置到 `system-repo` 对应目录。
- 发布：同步发布版本快照到 `system-repo` 对应目录。
- 不同公共资源之间路径隔离。
- `system-repo` 不写入具体 agent 私有配置或分身配置。

## 10. 数字分身保存 / 发布同步逻辑

### 10.1 仓库目标

每个用户一个独立用户仓库。

```text
user-{userId}-repo.git
```

### 10.2 用户个人资源同步

用户上传或创建的 skill、tool、mcp、知识库、a2ui 等个人资源，写入当前用户仓库根目录下的对应资源目录。

示例：

```text
user-{userId}-repo.git
  skills/
    {skillId}/
      manifest.md
      package/
  tools/
    {toolId}/
  mcp/
    {mcpId}/
  knowledge/
    {knowledgeId}/
  a2ui/
    {templateId}/
```

这些内容属于用户个人资源，不进入某个分身目录，也不进入某个分身 `.agent`。分身需要使用时，在当前分身 `.agent/xxx.md` 内记录引用关系。

### 10.3 分身普通文件同步

数字空间中对某个分身进行上传、创建、移动、删除时，只写入当前分身目录。

示例：

```text
user-{userId}-repo.git
  {avatarDir}/
    .agent/      # 页面隐藏
    file1.md
    file2.pdf
    病例资料/
    宣教材料/
```

这些文件属于当前分身，不进入用户仓库根目录，也不进入其他分身目录。

### 10.4 分身配置同步

分身保存 / 发布时，将当前分身配置写入：

```text
user-{userId}-repo.git
  {avatarDir}/
    .agent/
      xxx.md
```

### 10.5 旧逻辑调整

原有逻辑中，分身绑定的 skill、mcp、tool、prompt 等内容若直接同步到用户仓库根目录，需要迁移到：

```text
{avatarDir}/.agent/xxx.md
```

如果是用户自己上传或创建的 skill、tool、mcp、知识库、a2ui 等资源包，则迁移到用户仓库根目录对应资源目录，例如 `skills/{skillId}/`。

如果是分身配置中的绑定关系、prompt、profile，则迁移到当前分身 `{avatarDir}/.agent/xxx.md`。

如果是分身上传的普通文件，则迁移到当前分身 `{avatarDir}/`。

## 11. Git 同步服务要求

需要抽象统一 Git 同步服务，供 `system-repo`、`agents-repo`、`user-{userId}-repo` 三类仓库复用。

### 11.1 基础能力

- clone / pull 指定仓库。
- 写入或删除指定路径。
- `git add`、`git commit`、`git push`。
- 判断无变更时不创建空 commit。
- 按仓库加锁，避免并发写冲突。
- 记录最后一次 commitSha，供页面展示或排障使用。

### 11.2 本地服务器仓库副本

注意：本 PRD 前面描述的是 **Git 仓库内部结构**，不是本地服务器磁盘目录结构。

本地服务器只负责保存各 Git 仓库的 checkout 副本，目录位置通过配置决定。

```text
开发环境示例：
/Users/lijiajia/Desktop/agentCC-cc2rt/.run/avatar-spaces/repos/
  system/
  agents/
  users/
    {userId}/

部署环境示例：
/data/agentcc/avatar-spaces/repos/
  system/
  agents/
  users/
    {userId}/
```

说明：

- `repos/system/` 是 `system-repo` 的 checkout 副本。
- `repos/agents/` 是 `agents-repo` 的 checkout 副本。
- `repos/users/{userId}/` 是 `user-{userId}-repo` 的 checkout 副本。
- `repos/users/` 本身不是 Git 仓库，只是按用户组织 checkout 副本的服务器目录。
- `.run` 和 `/data` 只是不同环境的本地工作目录示例，不是 Git 仓库内的业务目录。
- 实际路径需要通过环境变量或配置项指定，例如 `AVATAR_SPACE_REPO_ROOT`。
- 写操作前对单个仓库加锁。

### 11.3 路径安全

所有文件操作必须校验路径：

- 禁止 `..` 路径穿越。
- 禁止写入 `.git`。
- 普通文件管理禁止写入 `.agent`。
- agent 普通文件管理只能写入 `agents-repo/{agentId}/`。
- 分身普通文件管理只能写入 `user-{userId}-repo/{avatarDir}/`，不能写入用户仓库根目录或其他分身目录。
- agent 保存 / 发布只能写入 `agents-repo/{agentId}/.agent/xxx.md`。
- 分身保存 / 发布只能写入 `user-{userId}-repo/{avatarDir}/.agent/xxx.md`。
- system 公共资源同步只能写入 `system-repo` 对应资源目录。
- 用户个人资源同步只能写入当前用户仓库根目录下的 `skills/`、`tools/`、`mcp/`、`knowledge/`、`a2ui/` 等资源目录。

## 12. 数据模型补充

文件树不入库，但需要有仓库定位信息。

建议在已有业务对象上补充或派生以下字段：

```text
agent:
  agentId
  agentsRepoUrl
  agentsRepoBranch
  agentDir
  agentMainFile
  lastCommitSha

user:
  userId
  userRepoUrl
  userRepoBranch
  lastCommitSha

avatar:
  avatarId
  userId
  avatarDir
  avatarMainFile
  displayName
  lastCommitSha

system:
  systemRepoUrl
  systemRepoBranch
  lastCommitSha
```

如果暂不扩表，可先通过配置或派生规则生成仓库 URL，但 PRD 约束是：

- agent 必须能解析到 `agents-repo` 和仓库内 `{agentId}`。
- user 必须能解析到自己的 `user-{userId}-repo`。
- avatar 必须能解析到所属 `user-{userId}-repo` 和仓库内 `{avatarDir}`。
- system 公共资源必须能解析到 `system-repo` 和仓库根目录下对应资源目录。

## 13. 兼容与迁移策略

### 13.1 Agent 迁移

- 读取时短期兼容 agent 根目录 `xxx.md`。
- 新保存 / 新发布只写 `agents-repo/{agentId}/.agent/xxx.md`。
- 可提供一次性迁移脚本，将旧 agent 根目录配置文件移动到 `{agentId}/.agent/xxx.md`。
- 如果已有旧结构 `agents-repo/agents/{agentId}/`，迁移到 `agents-repo/{agentId}/`。

### 13.2 System 迁移

- tool、mcp、skill、知识库、a2ui 后续发布统一写入 `system-repo` 根目录下对应资源目录。
- 如果已有旧结构 `system-repo/system/`，迁移到 `system-repo/` 根目录。
- 旧位置的公共资源可保留只读兼容一段时间。
- 新逻辑不再把公共资源写入 `agents-repo` 或用户仓库。

### 13.3 Avatar 迁移

- 读取时短期兼容用户仓库根目录下的旧分身配置文件。
- 新保存 / 新发布只写 `user-{userId}-repo/{avatarDir}/.agent/xxx.md`。
- 分身普通文件迁移到对应 `user-{userId}-repo/{avatarDir}/`。
- 用户个人资源迁移到用户仓库根目录对应资源目录。
- 如果已有旧结构 `users-repo/users/{userId}/`，迁移为独立的 `user-{userId}-repo`。

## 14. 验收标准

### 14.1 数字空间页面

- 能展示应用智能体和数字分身列表。
- 选择应用智能体后，展示 `agents-repo/{agentId}/` 下普通文件，不展示 `.agent`。
- 选择数字分身后，展示 `user-{userId}-repo/{avatarDir}/` 下普通文件，不展示 `.agent`。
- 数字分身页面不能展示用户仓库根目录的 `skills/`、`tools/`、`mcp/` 等个人资源目录。
- 上传、新建文件夹、重命名、移动、删除、下载、详情可交互。
- 页面不出现会话上传、会话产出、风险文件、审计、策略配额等旧模型内容。

### 14.2 Agent 同步

- 每个 agent 在 `agents-repo/{agentId}/` 下独立目录。
- agent 保存 / 发布后，配置写入 `agents-repo/{agentId}/.agent/xxx.md`。
- `.agent/` 下只要求保存 agent 主配置文件 `xxx.md`。
- 根目录 `xxx.md` 配置文件不再新增。
- 普通文件不被发布动作覆盖。

### 14.3 System 同步

- tool、mcp、skill、知识库、a2ui 保存 / 发布后进入 `system-repo` 根目录下对应资源目录。
- `system-repo` 不再额外套 `system/` 目录。
- `system-repo` 不写入具体 agent 私有配置。
- `system-repo` 不写入分身配置。

### 14.4 Avatar 同步

- 每个用户一个独立 Git 仓库。
- 用户级 skill、mcp、tool、知识库、a2ui 等资源写入用户仓库根目录对应资源目录。
- 分身普通文件写入 `user-{userId}-repo/{avatarDir}/`。
- 分身配置写入 `user-{userId}-repo/{avatarDir}/.agent/xxx.md`。
- 分身绑定的 skill、mcp、tool 等引用关系不再散落在用户仓库根目录。

### 14.5 Git 安全

- 普通文件操作无法写入 `.agent` 和 `.git`。
- 同一仓库并发写入有锁。
- 无变更不产生空 commit。
- 同步失败时返回明确错误，不吞掉失败状态。
