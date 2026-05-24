import { ToolRegistry } from "../../registry/ToolRegistry"
import GrepToolPart from "./GrepToolPart.vue"
import GlobToolPart from "./GlobToolPart.vue"
import ListToolPart from "./ListToolPart.vue"
import ReadToolPart from "./ReadToolPart.vue"

ToolRegistry.register({ name: "read", render: ReadToolPart })
ToolRegistry.register({ name: "list", render: ListToolPart })
ToolRegistry.register({ name: "glob", render: GlobToolPart })
ToolRegistry.register({ name: "grep", render: GrepToolPart })
