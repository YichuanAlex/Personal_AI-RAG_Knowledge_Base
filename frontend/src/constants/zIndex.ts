/** 全局 z-index 层级 — 集中管理，禁止散落裸数字 */
export const Z = {
  stickyHeader: 1,
  dropdown: 20,
  panel: 30,        // 侧边面板 / 非阻断式浮层
  drawer: 40,       // 详情抽屉 + 遮罩
  modal: 50,        // 阻断式弹窗
  modalOverModal: 60, // 弹窗之上的弹窗（如上传弹窗在上传中又弹确认）
  toast: 70,
  tooltip: 80,
} as const
