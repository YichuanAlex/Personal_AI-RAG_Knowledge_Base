package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;

import java.util.List;

/** 主循环消息扫描结果 — 每次迭代开始时解析消息列表得到 */
public record LoopScanResult(
    MessageInfo lastUser,
    MessageInfo lastFinished,
    List<MessagePart> tasks
) {}
