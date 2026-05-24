import { ToolRegistry } from "../../registry/ToolRegistry"
import WebfetchToolPart from "./WebfetchToolPart.vue"
import WebsearchToolPart from "./WebsearchToolPart.vue"

ToolRegistry.register({ name: "webfetch", render: WebfetchToolPart })
ToolRegistry.register({ name: "websearch", render: WebsearchToolPart })
