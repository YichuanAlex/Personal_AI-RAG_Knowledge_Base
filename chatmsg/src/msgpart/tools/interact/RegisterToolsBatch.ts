import { ToolRegistry } from "../../registry/ToolRegistry"
import BatchToolPart from "./BatchToolPart.vue"

ToolRegistry.register({ name: "batch", render: BatchToolPart })
