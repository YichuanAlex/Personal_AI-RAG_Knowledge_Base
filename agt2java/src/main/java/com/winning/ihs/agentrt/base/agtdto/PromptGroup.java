package com.winning.ihs.agentrt.base.agtdto;

/**
 * {@code prompt_async} 请求体中的群会商上下文（v0.7）。
 *
 * <p>一个对象承载两层语义：
 * <ul>
 *   <li><b>会话级</b>：{@link #id}、{@link #active} — 这条 session 属于哪个群、是否处于群会商模式</li>
 *   <li><b>本条消息级</b>：{@link #routing} — 用户这句话如何路由（host 总管 / direct 点名），可选</li>
 * </ul>
 *
 * <p>单 agent 会话不传 {@code group}。群模式下建议每条用户消息都带 {@code id} + {@code active=true}；
 * 仅有 slash、{@code @} 成员时才带 {@code routing}。
 *
 * <p>持久化：仅 {@code id}/{@code active} 写入 {@code session.data.group}；{@code routing} 不落 session，
 * 需要时写入 user message part 的 metadata。
 *
 * <pre>{@code
 * // 群里普通发言
 * { "id": "stock-team", "active": true }
 *
 * // @龙二 direct
 * { "id": "stock-team", "active": true,
 *   "routing": { "mode": "direct", "seatIds": ["lngtwo"], "source": "mention" } }
 * }</pre>
 */
public class PromptGroup {

    /** 群定义 ID，对应 GroupRegistry（如 {@code stock-team}）。不是 agent 名。 */
    private String id;

    /**
     * 是否群会商中。{@code false} 表示用户显式退群（等同 {@code POST /group/stop}）。
     * 省略时由 Jackson 反序列化为 {@code false}，因此群模式请求应显式传 {@code true}。
     */
    private boolean active;

    /** 本条用户消息的路由；无 slash / @ 时可省略（走 host 中性路径）。 */
    private PromptGroupRouting routing;

    public PromptGroup() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public PromptGroupRouting getRouting() { return routing; }
    public void setRouting(PromptGroupRouting routing) { this.routing = routing; }
}
