/**
 * 消息 Part 入口：加载 PART 映射与内置工具注册的副作用，并导出门面 API。
 */
import "../parts/registerPartMappings"
import "../tools/context/RegisterToolsFilesystem"
import "../tools/context/RegisterToolsWebfetch"
import "../tools/context/RegisterToolsMcpStatus"
import "../tools/context/RegisterToolsMcpCall"
import "../tools/interact/RegisterToolsTask"
import "../tools/interact/RegisterToolsBatch"
import "../tools/edit/RegisterToolsShellCode"
import "../tools/edit/RegisterToolsPatch"
import "../tools/interact/RegisterToolsUx"

export { Part } from "../core/PartFacade"
export type { ToolInfo } from "../core/PartFacade"
