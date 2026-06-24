package com.winning.ihs.agentrt.base.agtdto;

import com.winning.ihs.agentrt.chat.group.UtteranceKind;

import java.util.List;

/**
 * {@link PromptGroup#routing} — 单条用户消息的群路由（强类型 HTTP 契约）。
 *
 * <p>由 {@link GroupRoutingMapper} 转为领域对象 {@link com.winning.ihs.agentrt.chat.group.GroupRouting}，
 * 再经 {@link com.winning.ihs.agentrt.chat.group.GroupRouteResolver} 决定走 host（总管主持）还是
 * direct（{@link com.winning.ihs.agentrt.chat.group.GroupOrch} 按席派活）。
 *
 * <pre>{@code
 * // /讨论 — host 开议题
 * { "mode": "host", "utteranceKind": "OPEN_TOPIC", "slashCommand": "discuss", "source": "slash" }
 *
 * // @成员 — direct 点名
 * { "mode": "direct", "seatIds": ["lngtwo"], "utteranceKind": "DIRECT_TASK", "source": "mention" }
 * }</pre>
 */
public class PromptGroupRouting {

    /** 路由模式：{@code host} = 总管主持；{@code direct} = 绕过总管直接派席。 */
    public enum Mode { host, direct }

    /** 用户通过什么 UI 触发了本次路由（审计 / 日志用，一般不影响解析结果）。 */
    public enum Source { slash, mention, chip }

    private Mode mode;
    /** direct 模式下点名的席位 ID 列表（群定义里的 seat id，如 {@code lngtwo}）。 */
    private List<String> seatIds;
    /** 话语类型：开议题、续议、派任务等，见 {@link UtteranceKind}。 */
    private UtteranceKind utteranceKind;
    /** 斜杠命令名（不含 {@code /}），如 {@code discuss}、{@code continue}、{@code close}。 */
    private String slashCommand;
    private Source source;
    /** 一般为 {@code explicit}，表示用户显式操作而非 NL 推断。 */
    private String resolvedBy;

    public PromptGroupRouting() { }

    public Mode getMode() { return mode; }
    public void setMode(Mode mode) { this.mode = mode; }
    public List<String> getSeatIds() { return seatIds; }
    public void setSeatIds(List<String> seatIds) { this.seatIds = seatIds; }
    public UtteranceKind getUtteranceKind() { return utteranceKind; }
    public void setUtteranceKind(UtteranceKind utteranceKind) { this.utteranceKind = utteranceKind; }
    public String getSlashCommand() { return slashCommand; }
    public void setSlashCommand(String slashCommand) { this.slashCommand = slashCommand; }
    public Source getSource() { return source; }
    public void setSource(Source source) { this.source = source; }
    public String getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(String resolvedBy) { this.resolvedBy = resolvedBy; }
}
