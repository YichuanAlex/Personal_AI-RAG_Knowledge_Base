import bcrypt from "bcryptjs"
import type { PgYamlExecutor, PgYamlInitRow, PgYamlTableDef } from "./types"
import { toDbTime } from "./TimeFormat"

/**
 * 基于 YAML `init` 块的表数据种子写入
 *
 * 支持 insert_if_empty、ensure_by + ensure_rows；并对 password_plain、时间戳字段做约定转换。
 */
export class PgYamlInit {
  /**
   * 将 init 行转为可写入 PG 的键值（哈希密码、填充时间戳）
   *
   * @param row - YAML 中的原始行
   * @returns 供 INSERT 使用的列值
   */
  private static async prepareRowData(row: PgYamlInitRow): Promise<Record<string, unknown>> {
    const result: Record<string, unknown> = {}
    const now = toDbTime(Date.now())

    for (const [key, value] of Object.entries(row)) {
      if (key === "password_plain") {
        result.password = bcrypt.hashSync(value as string, 10)
      } else if (key === "created_at" && value === "now") {
        result[key] = now
      } else if (key === "updated_at" && value === "now") {
        result[key] = now
      } else {
        result[key] = value
      }
    }

    if (!("created_at" in result)) {
      result.created_at = now
    }
    if (!("updated_at" in result)) {
      result.updated_at = now
    }

    return result
  }

  /**
   * 表为空时批量插入
   *
   * @param pool - 连接池
   * @param table - 表名
   * @param rows - 待插入行
   * @returns 实际插入行数
   */
  private static async insertIfEmpty(
    pool: PgYamlExecutor,
    table: string,
    rows: PgYamlInitRow[],
  ): Promise<number> {
    const countResult = await pool.query<{ cnt: string }>(`SELECT COUNT(*) as cnt FROM ${table}`)
    const cnt = Number(countResult.rows[0]?.cnt ?? 0)
    if (cnt > 0) return 0

    let inserted = 0
    for (const row of rows) {
      const prepared = await PgYamlInit.prepareRowData(row)
      const cols = Object.keys(prepared)
      const values = Object.values(prepared)
      const placeholders = values.map((_, i) => `$${i + 1}`).join(", ")

      await pool.query(
        `INSERT INTO ${table} (${cols.join(", ")}) VALUES (${placeholders})`,
        values,
      )
      inserted++
    }
    return inserted
  }

  /**
   * 按唯一键列确保行存在（不存在则插入）
   *
   * @param pool - 连接池
   * @param table - 表名
   * @param rows - 候选行
   * @param ensureBy - 用于判重的列名
   * @returns 新插入行数
   */
  private static async ensureRows(
    pool: PgYamlExecutor,
    table: string,
    rows: PgYamlInitRow[],
    ensureBy: string,
  ): Promise<number> {
    let ensured = 0

    for (const row of rows) {
      const keyVal = row[ensureBy]
      const checkResult = await pool.query(`SELECT 1 FROM ${table} WHERE ${ensureBy} = $1`, [keyVal])

      if (checkResult.rows.length > 0) continue

      const prepared = await PgYamlInit.prepareRowData(row)
      const cols = Object.keys(prepared)
      const values = Object.values(prepared)
      const placeholders = values.map((_, i) => `$${i + 1}`).join(", ")

      await pool.query(
        `INSERT INTO ${table} (${cols.join(", ")}) VALUES (${placeholders})`,
        values,
      )
      ensured++
    }

    return ensured
  }

  /**
   * 对已有表定义执行全部 init 规则
   *
   * @param pool - pg Pool（与 PgYamlExecutor 兼容）
   * @param defs - 表定义列表（通常与 {@link PgYamlSchema.ensureTables} 使用同一批）
   */
  static async initTables(pool: PgYamlExecutor, defs: PgYamlTableDef[]): Promise<void> {
    for (const table of defs) {
      if (!table.init) continue

      const { insert_if_empty, rows, ensure_by, ensure_rows } = table.init

      if (insert_if_empty && rows && rows.length > 0) {
        const count = await PgYamlInit.insertIfEmpty(pool, table.table, rows)
        if (count > 0) {
          console.log(`[db_init] ${table.table}: 插入 ${count} 行 (insert_if_empty)`)
        }
      }

      if (ensure_by && ensure_rows && ensure_rows.length > 0) {
        const count = await PgYamlInit.ensureRows(pool, table.table, ensure_rows, ensure_by)
        if (count > 0) {
          console.log(`[db_init] ${table.table}: 确保插入 ${count} 行 (ensure_rows)`)
        }
      }
    }
  }
}
