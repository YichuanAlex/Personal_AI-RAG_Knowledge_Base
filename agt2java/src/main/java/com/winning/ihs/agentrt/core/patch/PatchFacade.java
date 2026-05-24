package com.winning.ihs.agentrt.core.patch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.patch.PatchHunks.*;

import java.io.IOException;
import java.util.Map;

/**
 * Patch 门面类 — 对应 TS 端 patch/Patch.ts。
 *
 * TS Patch 是一个门面类，提供静态方法：
 * - parsePatch(patchText): { hunks } — 解析 Begin/End Patch 文本
 * - applyPatch(patchText): AffectedPaths — 将解析后的 hunks 应用到文件系统
 *
 * Java 适配：简化版本覆盖核心 parsePatch/applyPatch。
 * 解析逻辑委托给 PatchParser，应用逻辑委托给 PatchApplier。
 */
public class PatchFacade {

    private PatchFacade() {} // 禁止实例化

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(PatchFacade.class);

    /**
     * 解析 Patch 文本为 hunks — 对应 TS 端 Patch.parsePatch()。
     */
    public static ParseResult parsePatch(String patchText) {
        return PatchParser.parsePatch(patchText);  // 委托给 PatchParser
    }

    /**
     * 解析并应用 Patch 到文件系统 — 对应 TS 端 Patch.applyPatch()。
     */
    public static AffectedPaths applyPatch(String patchText) throws IOException {
        return PatchApplier.applyPatch(patchText);  // 委托给 PatchApplier
    }
}