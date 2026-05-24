import { ToolRegistry } from "../../registry/ToolRegistry"
import TaskToolPart from "./TaskToolPart.vue"

ToolRegistry.register({ name: "task", render: TaskToolPart })
