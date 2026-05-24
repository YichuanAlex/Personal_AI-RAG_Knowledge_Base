/**
 * ⚠️ 死桩 — getId() 永远返回 undefined。
 * 原 Solid DnD 拖拽功能的占位实现，尚未移植到 Vue。
 * 所有依赖此模块的拖拽交互均无法正常工作，直到替换为 Vue DnD 实现。
 */

/** 原 Solid DnD 事件形状（仅类型） */
export type DragEvent = {
  draggable: { id: unknown }
  droppable: { id: unknown }
}

/** 占位：原 Solid DnD 工具 */
export const SolidDndDraggable = {
  getId(_event: unknown): string | undefined {
    return undefined
  },
}
