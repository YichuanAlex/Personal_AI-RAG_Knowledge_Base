import { ToolRegistry } from "../../registry/ToolRegistry"
import BashToolPart from "./BashToolPart.vue"
import EditToolPart from "./EditToolPart.vue"
import WriteBeginToolPart from "./WriteBeginToolPart.vue"
import WriteToolPart from "./WriteToolPart.vue"
import MultieditToolPart from "./MultieditToolPart.vue"

ToolRegistry.register({ name: "bash", render: BashToolPart })
ToolRegistry.register({ name: "edit", render: EditToolPart })
ToolRegistry.register({ name: "write_begin", render: WriteBeginToolPart })
ToolRegistry.register({ name: "write_content", render: WriteToolPart })
ToolRegistry.register({ name: "write", render: WriteToolPart })
ToolRegistry.register({ name: "multiedit", render: MultieditToolPart })
