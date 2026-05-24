import { ToolRegistry } from "../../registry/ToolRegistry"
// TodosToolPart: 待办清单仅在 Dock 展示，会话区不再渲染 todo_add/todo_get 卡片
// import TodosToolPart from "./TodosToolPart.vue"
import SurfaceToolPart from "./SurfaceToolPart.vue"
import QuestionToolPart from "./QuestionToolPart.vue"

// ToolRegistry.register({ name: "todo_add", render: TodosToolPart })
// ToolRegistry.register({ name: "todo_get", render: TodosToolPart })
ToolRegistry.register({ name: "question", render: SurfaceToolPart })
ToolRegistry.register({ name: "await_surface", render: SurfaceToolPart })
ToolRegistry.register({ name: "display_surface", render: SurfaceToolPart })
ToolRegistry.register({ name: "ask_question", render: QuestionToolPart })