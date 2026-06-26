package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.prompt.MaterialsLister;
import com.winning.ihs.agentrt.asset.space.WorkspaceRef;

import java.util.List;

/** 数字空间 {@code <dgspace>} 块 — 与 {@link EnvPromptBuilder} 合并为同一顶层段。 */
final class DgSpacePromptBuilder extends AbsSysPromptBuilder {

    static final DgSpacePromptBuilder INSTANCE = new DgSpacePromptBuilder();

    private DgSpacePromptBuilder() {
        super("dgspace");
    }

    @Override
    public String build(SysPromptContext ctx) {
        WorkspaceRef ref = RequestCtx.currentDgSpaceRef();
        if (ref == null) {
            return "";
        }
        List<String> files = MaterialsLister.listTopLevel(ref.materialsRoot());
        StringBuilder sb = new StringBuilder("\n\n<dgspace>\n");
        sb.append("  type: ").append(ref.type().name().toLowerCase()).append("\n");
        sb.append("  runtime_id: ").append(ref.runtimeId()).append("\n");
        if (zh()) {
            sb.append("  note: 用户业务资料与工作空间即 <env> 中的 cwd。read/list/grep/glob/write/edit 未指定路径时以 cwd 为根；")
                    .append("write/edit 仅可在 cwd 内创建或修改文件，禁止写到 cwd 之外。")
                    .append("新建或写入文件必须先 write_begin(path) 再 write_content(content)；短内容也走两阶段。")
                    .append("不可访问其他分身或 shared/ 只读区。")
                    .append("系统内部路径不可通过 fs 工具访问；技能参考材料已在 skill 工具输出中内联，勿再用 read 读取。")
                    .append("用户询问数字空间有哪些文件/内容时，只依据 files 或 list 工具结果回答。\n");
        } else {
            sb.append("  note: User materials and the workspace are env.cwd. read/list/grep/glob/write/edit default to cwd; ")
                    .append("writes must stay under cwd (no paths outside this workspace). ")
                    .append("For file writes use write_begin(path) then write_content(content); short files use the same two steps. ")
                    .append("Internal system paths are not accessible via fs tools; skill reference materials are inlined in skill tool output — do not read them again. ")
                    .append("When asked what is in the dgspace, answer only from files or successful list output.\n");
        }
        sb.append("  files: ").append(files).append("\n");
        sb.append("</dgspace>");
        return sb.toString();
    }

    static String buildDgSpaceBlock() {
        return INSTANCE.buildOrEmpty(SysPromptContext.empty());
    }
}
