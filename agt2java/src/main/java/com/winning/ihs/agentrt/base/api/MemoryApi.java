package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.tools.mem.MemoryListQuery;
import com.winning.ihs.agentrt.tools.mem.MemoryListResult;

import java.util.List;
import java.util.Map;

/**
 * 记忆 API — 宿主应用通过此接口管理 AgentRT 的记忆数据，无需 HTTP。
 *
 * <p>提供记忆的 CRUD 和搜索能力：
 * <ul>
 *   <li>{@link #create} — 新增记忆</li>
 *   <li>{@link #queryByUser} — 按用户搜索记忆</li>
 *   <li>{@link #getById} — 按记忆 ID 查询</li>
 *   <li>{@link #update} — 按记忆 ID 修改</li>
 *   <li>{@link #deleteById} — 按记忆 ID 删除</li>
 * </ul></p>
 *
 * <p>线程安全：所有方法可从任意线程调用。</p>
 */
public interface MemoryApi {

    // ── 新增 ──

    /**
     * 新增记忆 — 创建一条新记忆记录，自动生成 embedding。
     *
     * <p>内部会执行去重检查：如果同一 userId + workspaceScope + memoryType 下
     * 已存在高度相似的记忆（cosine > 去重阈值），将合并而非新增。</p>
     *
     * @param userId          用户标识（必填）
     * @param workspaceScope  工作空间作用域（null = 全局，空字符串 = 用户级）
     * @param memoryType      记忆类型（必填）：IDENTITY / PREFERENCE / PRACTICE / PROJECT_PORTRAIT / PROJECT_JOURNAL / PROJECT_LESSON
     * @param content         记忆内容文本（必填，长度上限 300 字符）
     * @return 创建的记忆对象（含 id、embedding、confidence 等自动填充字段）
     * @throws IllegalArgumentException 参数不合法时抛出
     */
    Memory create(String userId, String workspaceScope, MemoryType memoryType, String content);

    /**
     * 新增记忆（带 metadata） — 支持附加 JSON 元数据。
     *
     * @param userId          用户标识
     * @param workspaceScope  工作空间作用域
     * @param memoryType      记忆类型
     * @param content         记忆内容文本
     * @param metadata        附加元数据（null = 无附加）；如 portrait 的 chapter 信息
     * @return 创建的记忆对象
     */
    Memory create(String userId, String workspaceScope, MemoryType memoryType, String content,
                   Map<String, Object> metadata);

    // ── 查询 ──

    /**
     * 按用户搜索记忆 — 混合搜索（向量 70% + 文本 30%），按置信度加权排序。
     *
     * <p>搜索范围自动包含全局作用域（workspaceScope=""）的记忆，
     * 即用户级记忆（IDENTITY/PREFERENCE/PRACTICE）始终可见。</p>
     *
     * @param userId          用户标识
     * @param workspaceScope  工作空间作用域（null = 仅搜索全局记忆）
     * @param query           搜索文本
     * @param types           记忆类型过滤（null = 所有类型）
     * @param limit           最大返回数量（0 或 null = 默认 10）
     * @return 匹配的记忆列表，按相关性排序
     */
    List<Memory> queryByUser(String userId, String workspaceScope, String query,
                              List<MemoryType> types, Integer limit);

    /**
     * 按用户列出所有活跃记忆 — 不做搜索，直接列出指定作用域下的所有 ACTIVE 记忆。
     *
     * @param userId          用户标识
     * @param workspaceScope  工作空间作用域
     * @param limit           最大返回数量（0 或 null = 不限）
     * @return 记忆列表，按 memoryType + updatedAt 排序
     */
    List<Memory> listByUser(String userId, String workspaceScope, Integer limit);

    /**
     * 列出用户全部 ACTIVE 记忆（不限 workspaceScope）。
     *
     * @param userId 用户标识
     * @param limit  最大返回数量（0 或 null = 默认 200）
     * @return 记忆列表，按 updatedAt 降序
     */
    List<Memory> listAllByUser(String userId, Integer limit);

    /**
     * 跨 scope 混合搜索（向量 70% + 文本 30%）。
     *
     * @param userId 用户标识
     * @param query  搜索文本（必填）
     * @param types  记忆类型过滤（null = 所有类型）
     * @param limit  最大返回数量（0 或 null = 默认 50）
     * @return 匹配的记忆列表
     */
    List<Memory> searchAllByUser(String userId, String query,
                                  List<MemoryType> types, Integer limit);

    /**
     * 查询用户 Pin 记忆 — 仅返回 IDENTITY + PREFERENCE 类型，用于快速展示用户画像。
     *
     * @param userId 用户标识
     * @return Pin 记忆列表（最多 3 条）
     */
    List<Memory> loadPin(String userId);

    /**
     * 按记忆 ID 查询 — 返回单条记忆详情。
     *
     * @param memoryId 记忆 ID
     * @return 记忆对象；ID 不存在时返回 null
     */
    Memory getById(String memoryId);

    // ── 修改 ──

    /**
     * 按记忆 ID 修改 — 更新内容、类型或元数据，自动重新生成 embedding。
     *
     * @param memoryId  记忆 ID（必填）
     * @param content   新内容文本（null = 不修改）
     * @param memoryType 新记忆类型（null = 不修改）
     * @param metadata  新元数据 JSON（null = 不修改）
     * @return 更新后的记忆对象
     * @throws IllegalArgumentException memoryId 不存在时抛出
     */
    Memory update(String memoryId, String content, MemoryType memoryType, Map<String, Object> metadata);

    // ── 删除 ──

    /**
     * 按记忆 ID 删除 — 物理删除，不可恢复。
     *
     * @param memoryId 记忆 ID
     * @return true 表示删除成功；false 表示 ID 不存在
     */
    boolean deleteById(String memoryId);

    /**
     * 按记忆 ID 归档 — 软删除，将 status 改为 ARCHIVED，可后续恢复。
     *
     * @param memoryId 记忆 ID
     * @return true 表示归档成功；false 表示 ID 不存在或已归档
     */
    boolean archiveById(String memoryId);

    /** 管理 UI：合并全局 + 当前 ws scope，带筛选分页 */
    MemoryListResult listVisible(String userId, String directory, MemoryListQuery query);

    /** 管理 UI：统计 chips */
    Map<String, Object> summary(String userId, String directory);

    /** 恢复归档记忆 */
    boolean restoreById(String memoryId);
}
