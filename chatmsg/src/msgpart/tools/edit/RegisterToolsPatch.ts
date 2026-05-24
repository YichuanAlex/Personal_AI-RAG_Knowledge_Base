import { ToolRegistry } from "../../registry/ToolRegistry"
import ApplyPatchToolPart from "./ApplyPatchToolPart.vue"

ToolRegistry.register({ name: "apply_patch", render: ApplyPatchToolPart })
