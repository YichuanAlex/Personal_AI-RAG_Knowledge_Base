import { ToolRegistry } from "../../registry/ToolRegistry"
import McpStatusToolPart from "./McpStatusToolPart.vue"

ToolRegistry.register({ name: "mcp_status", render: McpStatusToolPart })