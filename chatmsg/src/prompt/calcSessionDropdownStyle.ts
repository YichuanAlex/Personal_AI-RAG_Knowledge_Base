/** 对话框底部下拉：菜单在触发器上方展开（fixed + bottom） */
export function calcSessionDropdownStyle(
  trigger: HTMLElement | null,
  minWidth = 200,
): Record<string, string> {
  if (!trigger) return { visibility: "hidden" }
  const rect = trigger.getBoundingClientRect()
  return {
    position: "fixed",
    bottom: `${globalThis.innerHeight - rect.top + 6}px`,
    left: `${Math.max(0, rect.left)}px`,
    minWidth: `${Math.max(rect.width, minWidth)}px`,
    zIndex: "9999",
  }
}
