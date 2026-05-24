/**
 * YAML 中单列定义（与 db_tables/*.yaml 对齐）
 */
export interface PgYamlColumnDef {
  name: string
  type: string
  primary_key?: boolean
  not_null?: boolean
  unique?: boolean
  default?: string | number
}

/**
 * YAML 中索引定义
 */
export interface PgYamlIndexDef {
  name: string
  columns: string[]
  orders?: string[]
}

/**
 * YAML init 块中的行（支持 password_plain、created_at/updated_at 的 "now" 等约定）
 */
export interface PgYamlInitRow {
  [key: string]: unknown
}

/**
 * 表级初始化数据配置（insert_if_empty / ensure_rows）
 */
export interface PgYamlInitBlock {
  insert_if_empty?: boolean
  rows?: PgYamlInitRow[]
  ensure_by?: string
  ensure_rows?: PgYamlInitRow[]
}

/**
 * YAML 整张表定义
 */
export interface PgYamlTableDef {
  table: string
  columns: PgYamlColumnDef[]
  indexes?: PgYamlIndexDef[]
  unique_together?: string[][]
  init?: PgYamlInitBlock | null
}

/**
 * 可执行 PostgreSQL 查询的最小接口（兼容 pg.Pool / pg.Client）
 */
export interface PgYamlExecutor {
  query<TRow = Record<string, unknown>>(queryText: string, values?: unknown[]): Promise<{ rows: TRow[] }>
}
