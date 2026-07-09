package com.winning.ihs.agentrt.rag.spi;

import com.winning.ihs.agentrt.rag.api.EvidencePacket;
import com.winning.ihs.agentrt.rag.api.GroundedAnswer;

/**
 * Grounded Answer Service — 基于 evidence 生成带引用回答。
 * Stub until Flash-3 implements.
 */
public interface GroundedAnswerService {
    GroundedAnswer answer(EvidencePacket packet);
}