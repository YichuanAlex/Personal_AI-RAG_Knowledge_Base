-- ============================================================
-- Agentic Backend — SQLite DDL (adapted from reference project)
-- Client-local project: single user, no hospital_soid, no multi-tenancy
-- SQLite adaptations: NUMERIC→INTEGER AUTOINCREMENT, JSONB→TEXT, TIMESTAMP→TEXT
-- ============================================================

-- 1. 智能体定义
CREATE TABLE IF NOT EXISTS agentrt_agent (
    app_agent_id          INTEGER PRIMARY KEY AUTOINCREMENT,
    agent_name            TEXT NOT NULL,
    agent_code            TEXT NOT NULL UNIQUE,
    agent_desc            TEXT,
    agent_type            INTEGER DEFAULT 1,
    agent_status          INTEGER DEFAULT 0,
    health_status         INTEGER DEFAULT 0,
    bound_system_code     TEXT,
    bound_system_name     TEXT,
    bound_system_version  TEXT,
    icon_config           TEXT,  -- JSON
    config                TEXT,  -- JSON
    prompt_template       TEXT,
    welcome_message       TEXT,
    current_version_id    INTEGER,  -- FK -> agentrt_version.version_id
    call_count            INTEGER DEFAULT 0,
    success_rate          INTEGER DEFAULT 0,
    avg_latency           INTEGER DEFAULT 0,
    token_consumption     INTEGER DEFAULT 0,
    last_called_at        TEXT,
    auto_fill_config      TEXT,  -- JSON
    auto_filled_at        TEXT,
    run_mode              TEXT,
    is_del                INTEGER DEFAULT 0,
    created_at            TEXT DEFAULT (datetime('now')),
    created_by            TEXT DEFAULT 'local-user',
    modified_at           TEXT,
    modified_by           TEXT
);

-- 2. 智能体版本
CREATE TABLE IF NOT EXISTS agentrt_version (
    version_id       INTEGER PRIMARY KEY AUTOINCREMENT,
    app_agent_id     INTEGER NOT NULL,
    version_no       TEXT,
    version_desc     TEXT,
    snapshot_config  TEXT,  -- JSON
    prev_version_id  INTEGER,
    release_note     TEXT,
    status           INTEGER DEFAULT 1,
    published_at     TEXT,
    published_by     TEXT DEFAULT 'local-user',
    is_del           INTEGER DEFAULT 0,
    created_at       TEXT DEFAULT (datetime('now')),
    created_by       TEXT DEFAULT 'local-user',
    modified_at      TEXT,
    modified_by      TEXT
);

-- 3. 分身实例
CREATE TABLE IF NOT EXISTS agentrt_avatar_instance (
    avatar_instance_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    avatar_code         TEXT NOT NULL UNIQUE,
    instance_name       TEXT NOT NULL,
    instance_desc       TEXT,
    icon_letter         TEXT,
    icon_config         TEXT,  -- JSON
    icon_url            TEXT,
    icon_file_key       TEXT,
    user_id             TEXT DEFAULT 'local-user',
    system_prompt       TEXT,
    model_id            TEXT,
    max_tokens          INTEGER,
    temperature         REAL,
    instance_status     INTEGER DEFAULT 0,
    total_sessions      INTEGER DEFAULT 0,
    today_sessions      INTEGER DEFAULT 0,
    active_sessions     INTEGER DEFAULT 0,
    memory_count        INTEGER DEFAULT 0,
    workspace_size      INTEGER DEFAULT 0,
    custom_config       TEXT,  -- JSON
    scheduled_cleanup_at TEXT,
    is_del              INTEGER DEFAULT 0,
    created_at          TEXT DEFAULT (datetime('now')),
    created_by          TEXT DEFAULT 'local-user',
    modified_at         TEXT,
    modified_by         TEXT
);

-- 4. 分身配置文件
CREATE TABLE IF NOT EXISTS agentrt_avatar_config_file (
    avatar_config_file_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    avatar_instance_id     INTEGER NOT NULL,
    file_name              TEXT NOT NULL,
    file_content           TEXT,
    parsed_json            TEXT,  -- JSON
    parse_status           TEXT DEFAULT 'parsed',
    parse_errors           TEXT,
    version                TEXT,
    is_del                 INTEGER DEFAULT 0,
    created_at             TEXT DEFAULT (datetime('now')),
    created_by             TEXT DEFAULT 'local-user',
    modified_at            TEXT,
    modified_by            TEXT
);

-- 5. 分身配置文件版本
CREATE TABLE IF NOT EXISTS agentrt_avatar_config_file_version (
    avatar_config_file_version_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    avatar_config_file_id          INTEGER NOT NULL,
    avatar_instance_id             INTEGER NOT NULL,
    file_name                      TEXT NOT NULL,
    file_content                   TEXT,
    parsed_json                    TEXT,  -- JSON
    parse_status                   TEXT DEFAULT 'parsed',
    parse_errors                   TEXT,
    version                        TEXT,
    change_source                  TEXT,
    created_at                     TEXT DEFAULT (datetime('now')),
    created_by                     TEXT DEFAULT 'local-user'
);

-- 6. 技能资源
CREATE TABLE IF NOT EXISTS agentcc_skill (
    skill_id               INTEGER PRIMARY KEY AUTOINCREMENT,
    skill_name             TEXT NOT NULL,
    skill_code             TEXT NOT NULL UNIQUE,
    skill_desc             TEXT,
    skill_type             INTEGER DEFAULT 1,
    skill_status           INTEGER DEFAULT 0,
    trigger_mode           TEXT,  -- JSON
    package_path           TEXT,
    package_hash           TEXT,
    call_count             INTEGER DEFAULT 0,
    version_no             TEXT DEFAULT '1.0.0',
    config                 TEXT,  -- JSON
    resource_scope         TEXT DEFAULT 'PUBLIC',
    owner_user_id          TEXT DEFAULT 'local-user',
    owner_app_agent_id     INTEGER,
    owner_avatar_instance_id INTEGER,
    is_del                 INTEGER DEFAULT 0,
    created_at             TEXT DEFAULT (datetime('now')),
    created_by             TEXT DEFAULT 'local-user',
    modified_at            TEXT,
    modified_by            TEXT
);

-- 7. 智能体-技能绑定
CREATE TABLE IF NOT EXISTS agentrt_skill (
    app_agent_skill_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    app_agent_id        INTEGER NOT NULL,
    skill_id            INTEGER NOT NULL,
    config              TEXT,  -- JSON
    is_del              INTEGER DEFAULT 0,
    created_at          TEXT DEFAULT (datetime('now')),
    created_by          TEXT DEFAULT 'local-user',
    modified_at         TEXT,
    modified_by         TEXT
);

-- 8. 分身-技能绑定
CREATE TABLE IF NOT EXISTS agentrt_avatar_instance_skill (
    instance_skill_id     INTEGER PRIMARY KEY AUTOINCREMENT,
    avatar_instance_id    INTEGER NOT NULL,
    skill_id              INTEGER NOT NULL,
    is_enabled            INTEGER DEFAULT 1,
    config                TEXT,  -- JSON
    bound_at              TEXT DEFAULT (datetime('now')),
    is_del                INTEGER DEFAULT 0,
    created_at            TEXT DEFAULT (datetime('now')),
    created_by            TEXT DEFAULT 'local-user',
    modified_at           TEXT,
    modified_by           TEXT
);

-- 9. 工具资源
CREATE TABLE IF NOT EXISTS agentcc_tool (
    tool_id                INTEGER PRIMARY KEY AUTOINCREMENT,
    tool_name              TEXT NOT NULL,
    tool_code              TEXT NOT NULL UNIQUE,
    tool_desc              TEXT,
    tool_type              INTEGER DEFAULT 1,
    tool_status            INTEGER DEFAULT 0,
    access_type            INTEGER DEFAULT 1,
    call_count             INTEGER DEFAULT 0,
    avg_latency            INTEGER DEFAULT 0,
    version_no             TEXT DEFAULT '1.0.0',
    icon_config            TEXT,  -- JSON
    input_schema           TEXT,  -- JSON
    output_schema          TEXT,  -- JSON
    config                 TEXT,  -- JSON
    resource_scope         TEXT DEFAULT 'PUBLIC',
    owner_user_id          TEXT DEFAULT 'local-user',
    owner_app_agent_id     INTEGER,
    owner_avatar_instance_id INTEGER,
    is_del                 INTEGER DEFAULT 0,
    created_at             TEXT DEFAULT (datetime('now')),
    created_by             TEXT DEFAULT 'local-user',
    modified_at            TEXT,
    modified_by            TEXT
);

-- 10. 智能体-工具绑定
CREATE TABLE IF NOT EXISTS agentrt_tool (
    app_agent_tool_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    app_agent_id       INTEGER NOT NULL,
    tool_id            INTEGER NOT NULL,
    priority           INTEGER,
    is_required        INTEGER,
    config             TEXT,  -- JSON
    is_del             INTEGER DEFAULT 0,
    created_at         TEXT DEFAULT (datetime('now')),
    created_by         TEXT DEFAULT 'local-user',
    modified_at        TEXT,
    modified_by        TEXT
);

-- 11. 分身-工具绑定
CREATE TABLE IF NOT EXISTS agentrt_avatar_instance_tool (
    instance_tool_id     INTEGER PRIMARY KEY AUTOINCREMENT,
    avatar_instance_id   INTEGER NOT NULL,
    tool_id              INTEGER NOT NULL,
    is_enabled           INTEGER DEFAULT 1,
    config               TEXT,  -- JSON
    bound_at             TEXT DEFAULT (datetime('now')),
    is_del               INTEGER DEFAULT 0,
    created_at           TEXT DEFAULT (datetime('now')),
    created_by           TEXT DEFAULT 'local-user',
    modified_at          TEXT,
    modified_by          TEXT
);

-- 12. MCP 服务
CREATE TABLE IF NOT EXISTS agentcc_mcp_service (
    mcp_service_id          INTEGER PRIMARY KEY AUTOINCREMENT,
    service_name            TEXT NOT NULL,
    service_code            TEXT NOT NULL UNIQUE,
    service_desc            TEXT,
    service_type            INTEGER DEFAULT 2,
    service_status          INTEGER DEFAULT 0,
    endpoint_url            TEXT,
    auth_type               INTEGER DEFAULT 1,
    auth_config             TEXT,  -- JSON
    config                  TEXT,  -- JSON
    sync_config             TEXT,  -- JSON
    connection_count        INTEGER DEFAULT 0,
    tool_count              INTEGER DEFAULT 0,
    call_count              INTEGER DEFAULT 0,
    avg_latency             INTEGER DEFAULT 0,
    last_connected_at       TEXT,
    last_error              TEXT,
    resource_scope          TEXT DEFAULT 'PUBLIC',
    owner_user_id           TEXT DEFAULT 'local-user',
    owner_app_agent_id      INTEGER,
    owner_avatar_instance_id INTEGER,
    is_del                  INTEGER DEFAULT 0,
    created_at              TEXT DEFAULT (datetime('now')),
    created_by              TEXT DEFAULT 'local-user',
    modified_at             TEXT,
    modified_by             TEXT
);

-- 13. 智能体-MCP绑定
CREATE TABLE IF NOT EXISTS agentrt_mcp (
    app_agent_mcp_service_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    app_agent_id              INTEGER NOT NULL,
    mcp_service_id            INTEGER NOT NULL,
    config                    TEXT,  -- JSON
    is_enabled                INTEGER DEFAULT 1,
    is_del                    INTEGER DEFAULT 0,
    created_at                TEXT DEFAULT (datetime('now')),
    created_by                TEXT DEFAULT 'local-user',
    modified_at               TEXT,
    modified_by               TEXT
);

-- 14. 分身-MCP绑定
CREATE TABLE IF NOT EXISTS agentrt_avatar_instance_mcp_service (
    avatar_instance_mcp_service_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    avatar_instance_id              INTEGER NOT NULL,
    mcp_service_id                  INTEGER NOT NULL,
    is_enabled                      INTEGER DEFAULT 1,
    config                          TEXT,  -- JSON
    bound_at                        TEXT DEFAULT (datetime('now')),
    is_del                          INTEGER DEFAULT 0,
    created_at                      TEXT DEFAULT (datetime('now')),
    created_by                      TEXT DEFAULT 'local-user',
    modified_at                     TEXT,
    modified_by                     TEXT
);

-- 15. A2UI 模板
CREATE TABLE IF NOT EXISTS agentcc_a2ui_template (
    template_id            INTEGER PRIMARY KEY AUTOINCREMENT,
    surface_id             TEXT,
    template_name          TEXT NOT NULL,
    template_desc          TEXT,
    category               TEXT,
    tags                   TEXT,  -- JSON
    scenarios              TEXT,  -- JSON
    risk_level             INTEGER DEFAULT 2,
    visibility_scopes      TEXT,  -- JSON
    template_status        INTEGER DEFAULT 0,
    current_version_id     INTEGER,
    component_summary      TEXT,  -- JSON
    context_params         TEXT,  -- JSON
    load_events            TEXT,  -- JSON
    action_events          TEXT,  -- JSON
    action_count           INTEGER DEFAULT 0,
    icon_config            TEXT,  -- JSON
    sort_order             INTEGER DEFAULT 100,
    operation_remark       TEXT,
    call_count             INTEGER DEFAULT 0,
    last_called_at         TEXT,
    resource_scope         TEXT DEFAULT 'PUBLIC',
    owner_user_id          TEXT DEFAULT 'local-user',
    owner_app_agent_id     INTEGER,
    owner_avatar_instance_id INTEGER,
    is_del                 INTEGER DEFAULT 0,
    created_at             TEXT DEFAULT (datetime('now')),
    created_by             TEXT DEFAULT 'local-user',
    modified_at            TEXT,
    modified_by            TEXT
);

-- 16. A2UI 模板版本
CREATE TABLE IF NOT EXISTS agentcc_a2ui_template_version (
    version_id             INTEGER PRIMARY KEY AUTOINCREMENT,
    template_id            INTEGER NOT NULL,
    version_no             TEXT,
    file_name              TEXT,
    file_size              INTEGER,
    file_hash              TEXT,
    storage_key            TEXT,
    validation_status      INTEGER DEFAULT 1,
    validation_message     TEXT,
    failure_reason         TEXT,
    parsed_surface_id      TEXT,
    catalog_description    TEXT,
    catalog_keywords       TEXT,  -- JSON
    catalog_stage          TEXT,
    catalog_status_code    TEXT,
    catalog_mode           TEXT,
    component_summary      TEXT,  -- JSON
    context_params         TEXT,  -- JSON
    load_events            TEXT,  -- JSON
    action_events          TEXT,  -- JSON
    raw_json               TEXT,  -- JSON
    version_note           TEXT,
    is_current             INTEGER DEFAULT 0,
    is_del                 INTEGER DEFAULT 0,
    created_at             TEXT DEFAULT (datetime('now')),
    created_by             TEXT DEFAULT 'local-user',
    modified_at            TEXT,
    modified_by            TEXT
);

-- 17. 智能体-A2UI绑定
CREATE TABLE IF NOT EXISTS agentrt_a2ui_template (
    agentrt_a2ui_template_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    app_agent_id              INTEGER NOT NULL,
    template_id               INTEGER NOT NULL,
    bind_status               INTEGER DEFAULT 1,
    config                    TEXT,  -- JSON
    is_del                    INTEGER DEFAULT 0,
    created_at                TEXT DEFAULT (datetime('now')),
    created_by                TEXT DEFAULT 'local-user',
    modified_at               TEXT,
    modified_by               TEXT
);

-- 18. 分身-A2UI绑定
CREATE TABLE IF NOT EXISTS agentrt_avatar_instance_a2ui_template (
    avatar_instance_a2ui_template_id  INTEGER PRIMARY KEY AUTOINCREMENT,
    avatar_instance_id                INTEGER NOT NULL,
    template_id                       INTEGER NOT NULL,
    version_id                        INTEGER,
    is_enabled                        INTEGER DEFAULT 1,
    config                            TEXT,  -- JSON
    bound_at                          TEXT DEFAULT (datetime('now')),
    is_del                            INTEGER DEFAULT 0,
    created_at                        TEXT DEFAULT (datetime('now')),
    created_by                        TEXT DEFAULT 'local-user',
    modified_at                       TEXT,
    modified_by                       TEXT
);

-- ============================================================
-- 会话/记忆表 — 由 agt2java runtime 管理，agentic 只做读/桥接
-- 但需要在 SQLite 中创建以支持本地查询
-- ============================================================

-- 19. 会话
CREATE TABLE IF NOT EXISTS agentrt_session (
    id          TEXT PRIMARY KEY,
    user_id     TEXT NOT NULL DEFAULT 'local-user',
    project_id  TEXT DEFAULT 'default',
    directory   TEXT,
    title       TEXT,
    status      INTEGER DEFAULT 1,
    data        TEXT,
    created_at  TEXT DEFAULT (datetime('now')),
    updated_at  TEXT DEFAULT (datetime('now'))
);

-- 20. 消息
CREATE TABLE IF NOT EXISTS agentrt_message (
    id          TEXT PRIMARY KEY,
    session_id  TEXT NOT NULL,
    message_id  TEXT,
    data        TEXT,
    created_at  TEXT DEFAULT (datetime('now')),
    updated_at  TEXT DEFAULT (datetime('now'))
);

-- 21. 消息片段
CREATE TABLE IF NOT EXISTS agentrt_part (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    message_id  TEXT NOT NULL,
    session_id  TEXT NOT NULL,
    data        TEXT,
    created_at  TEXT DEFAULT (datetime('now')),
    updated_at  TEXT DEFAULT (datetime('now'))
);

-- 22. 记忆
CREATE TABLE IF NOT EXISTS agentrt_memory (
    id              TEXT PRIMARY KEY,
    directory       TEXT,
    user_id         TEXT NOT NULL DEFAULT 'local-user',
    path            TEXT,
    content         TEXT,
    content_tokens  TEXT,
    content_hash    TEXT,
    workspace_scope TEXT,
    memory_type     TEXT,
    description     TEXT,
    confidence      REAL DEFAULT 0,
    embedding       TEXT,  -- vector stored as text
    source          TEXT,
    metadata        TEXT,  -- JSON
    created_at      TEXT DEFAULT (datetime('now')),
    updated_at      TEXT DEFAULT (datetime('now'))
);

-- 23. 记忆归档
CREATE TABLE IF NOT EXISTS agentrt_memory_archive (
    id              TEXT PRIMARY KEY,
    original_id     TEXT,
    original_path   TEXT,
    content         TEXT,
    confidence      REAL,
    type            TEXT,
    directory       TEXT,
    user_id         TEXT NOT NULL DEFAULT 'local-user',
    archived_at     TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 24. 审计日志
CREATE TABLE IF NOT EXISTS agentrt_audit_log (
    id              TEXT PRIMARY KEY,
    operation       TEXT NOT NULL,
    directory       TEXT,
    user_id         TEXT NOT NULL DEFAULT 'local-user',
    path            TEXT,
    source          TEXT,
    confidence      REAL,
    content_snippet TEXT,
    timestamp       TEXT NOT NULL DEFAULT (datetime('now'))
);

-- 25. 工作空间
CREATE TABLE IF NOT EXISTS agentrt_workspace (
    id          TEXT PRIMARY KEY,
    name        TEXT NOT NULL,
    directory   TEXT NOT NULL,
    userId      TEXT,
    created_at  TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at  TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE INDEX IF NOT EXISTS idx_agentrt_workspace_user ON agentrt_workspace(userId, directory);
CREATE INDEX IF NOT EXISTS idx_agentrt_workspace_directory ON agentrt_workspace(directory);
