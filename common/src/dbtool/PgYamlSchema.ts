import yaml from "js-yaml"
import { access, readdir, readFile } from "node:fs/promises"
import { join } from "node:path"
import type { PgYamlColumnDef, PgYamlExecutor, PgYamlTableDef } from "./types"

/**
 * 同步选项
 */
export interface PgYamlEnsureOptions {
  /** PostgreSQL schema，默认 public */
  schema?: string
}

/**
 * 从目录加载 YAML 表定义时的选项
 */
export interface PgYamlLoadTableDefsOptions {
  /**
   * 目录不可访问时的错误文案；可为函数以便带上 `dir`
   * 不传则使用：`db_tables 目录不存在: <dir>`
   */
  missingDirectoryMessage?: string | ((dir: string) => string)
}

/**
 * PostgreSQL 表结构同步（YAML 定义）
 *
 * 将 `db_tables/*.yaml` 风格的定义应用到指定连接：建表、补列、主键兜底、建索引。
 * 各业务模块各自持有 YAML 目录与数据库连接，共享同一套逻辑即可。
 *
 * 核心功能：
 * - 从目录加载全部 YAML 表定义
 * - CREATE TABLE IF NOT EXISTS
 * - 为已存在表补齐 YAML 中新增列（ADD COLUMN IF NOT EXISTS）
 * - 无主键时的 PRIMARY KEY 兜底
 * - CREATE INDEX IF NOT EXISTS
 */
export class PgYamlSchema {
  /**
   * 读取目录下所有 `.yaml` 并解析为表定义
   *
   * @param dir - 绝对路径或相对 cwd 的目录
   * @param options - 目录缺失时的提示
   * @returns 表定义列表（文件名顺序不保证，调用方如需顺序可自行排序）
   */
  static async loadTableDefsFromDir(
    dir: string,
    options?: PgYamlLoadTableDefsOptions,
  ): Promise<PgYamlTableDef[]> {
    try {
      await access(dir)
    } catch {
      const msg =
        typeof options?.missingDirectoryMessage === "function"
          ? options.missingDirectoryMessage(dir)
          : options?.missingDirectoryMessage ?? `db_tables 目录不存在: ${dir}`
      throw new Error(msg)
    }
    const files = await readdir(dir)
    const yamlFiles = files.filter((file) => file.endsWith(".yaml"))
    const defs: PgYamlTableDef[] = []
    for (const file of yamlFiles) {
      const text = await readFile(join(dir, file), "utf-8")
      defs.push(yaml.load(text) as PgYamlTableDef)
    }
    return defs
  }

  /**
   * 将表定义应用到数据库
   *
   * @param db - pg Pool / Client 等
   * @param defs - 表定义数组
   * @param options - 可选 schema
   */
  static async ensureTables(db: PgYamlExecutor, defs: PgYamlTableDef[], options?: PgYamlEnsureOptions): Promise<void> {
    const schema = options?.schema ?? "public"
    for (const table of defs) {
      await db.query(this.createTableSql(table))
      await this.ensureColumns(db, table, schema)
      const primaryKeys = table.columns.filter((col) => col.primary_key).map((col) => col.name)
      await this.ensurePrimaryKey(db, table.table, primaryKeys, schema)
      for (const sql of this.createIndexSql(table)) {
        await db.query(sql)
      }
    }
  }

  /**
   * 生成 CREATE TABLE SQL
   *
   * @param table - 表定义
   * @returns 建表 SQL
   */
  private static createTableSql(table: PgYamlTableDef): string {
    const colDefs: string[] = []
    const primaryKeys: string[] = []
    for (const col of table.columns) {
      let sql = `${col.name} ${col.type}`
      if (col.primary_key) primaryKeys.push(col.name)
      if (col.not_null) sql += " NOT NULL"
      if (col.unique) sql += " UNIQUE"
      if (col.default !== undefined) sql += ` DEFAULT ${col.default}`
      colDefs.push(sql)
    }
    if (primaryKeys.length > 0) {
      colDefs.push(`PRIMARY KEY (${primaryKeys.join(", ")})`)
    }
    for (const cols of table.unique_together ?? []) {
      if (cols.length > 0) colDefs.push(`UNIQUE (${cols.join(", ")})`)
    }
    return `CREATE TABLE IF NOT EXISTS ${table.table} (\n  ${colDefs.join(",\n  ")}\n)`
  }

  /**
   * 生成 CREATE INDEX SQL 列表
   *
   * @param table - 表定义
   * @returns 索引 SQL 列表
   */
  private static createIndexSql(table: PgYamlTableDef): string[] {
    return (table.indexes ?? []).map((idx) => {
      let colDef = idx.columns.join(", ")
      if (idx.orders && idx.orders.length === idx.columns.length) {
        colDef = idx.columns.map((col, i) => `${col} ${idx.orders![i]}`).join(", ")
      }
      return `CREATE INDEX IF NOT EXISTS ${idx.name} ON ${table.table}(${colDef})`
    })
  }

  /**
   * 为已存在的表补齐 YAML 中定义但库里缺失的列
   *
   * @param db - 执行器
   * @param table - 表定义
   * @param schema - 表所在 schema
   */
  private static async ensureColumns(db: PgYamlExecutor, table: PgYamlTableDef, schema: string): Promise<void> {
    const { rows } = await db.query<{ column_name: string }>(
      `SELECT column_name FROM information_schema.columns
       WHERE table_schema = $1 AND table_name = $2`,
      [schema, table.table],
    )
    const existing = new Set(rows.map((r) => r.column_name))
    for (const col of table.columns) {
      if (col.primary_key) continue
      if (existing.has(col.name)) continue
      const frag = this.addColumnFragment(col)
      await db.query(`ALTER TABLE ${table.table} ADD COLUMN IF NOT EXISTS ${frag}`)
    }
  }

  /**
   * 生成 ADD COLUMN 子句（列名 + 类型与约束）
   *
   * @param col - 列定义
   * @returns ALTER 片段
   */
  private static addColumnFragment(col: PgYamlColumnDef): string {
    let frag = `${col.name} ${col.type}`
    if (col.default !== undefined) frag += ` DEFAULT ${col.default}`
    if (col.not_null) frag += " NOT NULL"
    if (col.unique) frag += " UNIQUE"
    return frag
  }

  /**
   * 补齐主键约束（历史表结构兜底）
   *
   * @param db - 执行器
   * @param tableName - 表名
   * @param primaryKeys - 主键列
   * @param schema - 表所在 schema
   */
  private static async ensurePrimaryKey(
    db: PgYamlExecutor,
    tableName: string,
    primaryKeys: string[],
    schema: string,
  ): Promise<void> {
    if (primaryKeys.length === 0) return
    const result = await db.query(
      `SELECT 1
       FROM information_schema.table_constraints
       WHERE table_schema = $1
         AND table_name = $2
         AND constraint_type = 'PRIMARY KEY'`,
      [schema, tableName],
    )
    if (result.rows.length > 0) return
    await db.query(
      `ALTER TABLE ${tableName}
       ADD CONSTRAINT ${tableName}_pk PRIMARY KEY (${primaryKeys.join(", ")})`,
    )
  }
}
