import { ToolRegistry } from "../../registry/ToolRegistry"
import McpCallToolPart from "./McpCallToolPart.vue"

ToolRegistry.register({ name: "mcp_call", render: McpCallToolPart })
