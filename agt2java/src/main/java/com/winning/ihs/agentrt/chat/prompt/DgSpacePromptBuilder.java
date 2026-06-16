package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceMaterialsLister;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSpaceRef;

import java.util.List;

/** 数字空间 {@code <dgspace>} 块。 */
final class DgSpacePromptBuilder {

    private DgSpacePromptBuilder() {
    }

    static String buildDgSpaceBlock() {
        DgSpaceSpaceRef ref = RequestCtx.currentDgSpaceRef();
        if (ref == null) {
            return "";
        }
        List<String> files = DgSpaceMaterialsLister.listTopLevel(ref.materialsRoot());
        StringBuilder sb = new StringBuilder("\n\n<dgspace>\n");
        sb.append("  type: ").append(ref.type().name().toLowerCase()).append("\n");
        sb.append("  runtime_id: ").append(ref.runtimeId()).append("\n");
        sb.append("  materials_root: ").append(ref.materialsRoot()).append("\n");
        if (AgentRTProp.INSTANCE.isZh()) {
            sb.append("  note: 用户业务资料在 materials_root。read/list/grep/glob/write/edit 未指定路径时以此目录为根；")
                    .append("write/edit 仅可在此目录内创建或修改文件，禁止写到 materials_root 之外。")
                    .append("不可访问其他分身或 shared/ 只读区。")
                    .append(".agent/ 为系统运行时配置（已通过身份段加载，fs 工具不可读不可写）；")
                    .append("用户询问数字空间有哪些文件/内容时，只依据 files 或 list 工具结果回答，")
                    .append("不得列举 .agent/ 下文件，不得声称 read 读到了 .agent 内容。\n");
        } else {
            sb.append("  note: User materials live under materials_root. read/list/grep/glob/write/edit default to this directory; ")
                    .append("writes must stay under materials_root (no paths outside this workspace). ")
                    .append(".agent/ and system bundle asset dirs are not readable or writable via fs tools. ")
                    .append("When asked what is in the dgspace, answer only from files or successful list output; ")
                    .append("do not enumerate .agent/ or claim read access to it.\n");
        }
        sb.append("  files: ").append(files).append("\n");
        sb.append("</dgspace>");
        return sb.toString();
    }
}
